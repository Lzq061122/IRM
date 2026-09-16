/*
 * IRM-005 / V01 —— 设备侧**正文 oracle**（对 F01 的直接回应）
 *
 * 它解决的问题
 * ------------
 * 旧 A1 的"真值"来自**被测装饰自己的 rect**：先从 `[data-irm-id]` 取装饰坐标，
 * 点它，再比对回调 id。审计（F01）指出这只证明"某个装饰能被点击并回传自身 id"，
 * 不能证明"动作命中了正文里那一次 word occurrence"。
 *
 * 本脚本提供的目标几何**完全不读装饰节点**：
 *   1. 从 `irm005-oracle.json`（离线由 EPUB 源文本推出）拿到 (blockIndex, charStart, charEnd)；
 *   2. 在**正文块**（p/h1..h6/aside/... 的叶块，与离线规则一致）上建 DOM `Range`；
 *   3. 由 `Range.getClientRects()` 得到**字符级几何**，再取"中间那个字符"的矩形中心作为施测点。
 * 装饰 rect 只在 Kotlin 侧当**诊断量**（比对装饰是否落在同一字符区间），从不参与真值。
 *
 * 坐标口径：本脚本返回的一切坐标都是 **CSS px、相对视口**（getBoundingClientRect 的原始值）。
 * Readium 的命中测试用的是 `event.clientX/clientY`（同为 CSS px），
 * 所以 `caretRangeFromPoint` 与 Readium 的 `event.point / devicePixelRatio` 可以直接互相比对，
 * 不需要任何屏幕坐标标定 —— 标定只影响"我们往哪儿点"，不影响判定。
 *
 * 注入方式：SpikeActivity/Irm005Acceptance 在每次 `onPageLoaded` 后以 IIFE 形式注入，
 * 只定义 `window.__irm005o`，不注册任何监听、不改 DOM、不写 bridge。
 */
(function (global) {
    'use strict';

    var BLOCK_SELECTOR =
        'p,h1,h2,h3,h4,h5,h6,li,blockquote,td,dd,dt,figcaption,pre,div,' +
        'aside,section,article,figure,header,footer,main,ul,ol,dl,table,caption';
    var NESTED_SELECTOR = BLOCK_SELECTOR;

    var diagnostics = {
        installed: false,
        blockCount: 0,
        lastError: null,
        locateCalls: 0,
        caretSupported: null
    };

    // ------------------------------------------------------------------ 块枚举

    /** 叶块：块级元素中不含其它块级元素、且文本非空者（顺序 = 文档顺序）。 */
    function blocks() {
        var all = document.body ? document.body.querySelectorAll(NESTED_SELECTOR) : [];
        var out = [];
        for (var i = 0; i < all.length; i += 1) {
            var el = all[i];
            if (el.querySelector(NESTED_SELECTOR)) {
                continue;
            }
            var text = el.textContent || '';
            if (text.replace(/[^\S\u00a0]/g, '').length === 0) {
                continue;
            }
            out.push(el);
        }
        return out;
    }

    function shortPrefix(text) {
        return (text || '').replace(/[\n\r\t]/g, '\\n').slice(0, 24);
    }

    /** 诊断用：块清单。真实设备上块索引对不上时，靠它定位是哪一类 DOM 差异。 */
    function blockInventory() {
        var els = blocks();
        var out = [];
        for (var i = 0; i < els.length; i += 1) {
            var t = els[i].textContent || '';
            out.push({
                i: i,
                tag: els[i].tagName ? els[i].tagName.toLowerCase() : '?',
                rawLen: t.length,
                prefix: shortPrefix(t)
            });
        }
        diagnostics.blockCount = out.length;
        return JSON.stringify(out);
    }

    // ------------------------------------------------------------------ 字符区间 -> Range

    /**
     * 把"块内第 [start, end) 个字符"翻译成 DOM Range。
     * 块文本 = 块内文本节点按文档顺序拼接，因此绝对偏移可以直接摊到文本节点上。
     */
    function rangeOf(el, start, end) {
        var walker = document.createTreeWalker(el, NodeFilter.SHOW_TEXT, null, false);
        var acc = 0;
        var startNode = null;
        var startOffset = 0;
        var endNode = null;
        var endOffset = 0;
        var node;
        while ((node = walker.nextNode())) {
            var len = node.nodeValue ? node.nodeValue.length : 0;
            if (startNode === null && start < acc + len) {
                startNode = node;
                startOffset = start - acc;
            }
            if (endNode === null && end <= acc + len) {
                endNode = node;
                endOffset = end - acc;
            }
            acc += len;
            if (startNode !== null && endNode !== null) {
                break;
            }
        }
        if (startNode === null || endNode === null) {
            return null;
        }
        var range = document.createRange();
        range.setStart(startNode, startOffset);
        range.setEnd(endNode, endOffset);
        return range;
    }

    function rectJson(r) {
        return {
            left: r.left,
            top: r.top,
            right: r.right,
            bottom: r.bottom,
            width: r.width,
            height: r.height,
            centerX: r.left + r.width / 2,
            centerY: r.top + r.height / 2
        };
    }

    function rectListOf(range) {
        var out = [];
        var rs = range.getClientRects();
        for (var i = 0; i < rs.length; i += 1) {
            var r = rs[i];
            if (r.width <= 0 || r.height <= 0) {
                continue;
            }
            out.push(rectJson(r));
        }
        if (out.length === 0) {
            var b = range.getBoundingClientRect();
            if (b.width > 0 && b.height > 0) {
                out.push(rectJson(b));
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ 定位一个 oracle 目标

    /**
     * entry: {id, blockIndex, charStart, charEnd, surface, blockTag,
     *         rawContextBefore, rawContextAfter, contextBefore, contextAfter}
     *
     * 返回 matchKind 的语义（严格区分，绝不含糊）：
     *   - EXACT      ：块内 substring(charStart,charEnd) 与 surface 逐字符相等
     *   - REBASED    ：偏移对不上，但在该块内 surface 只出现一次，改用该处（并如实记下）
     *   - UNRESOLVED ：块索引越界 / 块被改写 / surface 在块内不唯一或不存在
     */
    function locate(entryJson) {
        diagnostics.locateCalls += 1;
        var entry = typeof entryJson === 'string' ? JSON.parse(entryJson) : entryJson;
        var els = blocks();
        var result = {
            id: entry.id,
            matchKind: 'UNRESOLVED',
            reason: null,
            blockCount: els.length,
            blockIndex: entry.blockIndex,
            blockTag: null,
            charStart: null,
            charEnd: null,
            surfaceInDom: null,
            contextOk: false,
            contextMode: 'FAILED',
            rects: [],
            point: null,
            tapCharIndex: null
        };

        if (entry.blockIndex === null || entry.blockIndex === undefined) {
            result.reason = 'ORACLE_CROSS_BLOCK_ONLY';
            return JSON.stringify(result);
        }
        if (entry.blockIndex >= els.length) {
            result.reason = 'BLOCK_INDEX_OUT_OF_RANGE';
            return JSON.stringify(result);
        }

        var el = els[entry.blockIndex];
        var text = el.textContent || '';
        result.blockTag = el.tagName ? el.tagName.toLowerCase() : '?';

        var start = entry.charStart;
        var end = entry.charEnd;
        if (start !== null && end !== null && text.substring(start, end) === entry.surface) {
            result.matchKind = 'EXACT';
        } else {
            var first = text.indexOf(entry.surface);
            var last = text.lastIndexOf(entry.surface);
            if (first >= 0 && first === last) {
                start = first;
                end = first + entry.surface.length;
                result.matchKind = 'REBASED';
                result.reason = 'OFFSET_MISMATCH_UNIQUE_SURFACE_IN_BLOCK';
            } else {
                result.reason = first < 0
                    ? 'SURFACE_NOT_IN_BLOCK'
                    : ('SURFACE_AMBIGUOUS_IN_BLOCK(' + (last - first + 1) + ')');
                return JSON.stringify(result);
            }
        }

        result.charStart = start;
        result.charEnd = end;
        result.surfaceInDom = text.substring(start, end);

        // 上下文核对：先比 raw 窗口（源文本与 DOM 逐字节一致的情形），
        // 失败再比"空白规范化后"的窗口（DOM 里的换行缩进会被折叠）。
        // 两者都不过 ⇒ oracle 与当前 DOM 不是同一段文本，判定为无法测量，绝不放行。
        var ctx = checkContext(text, start, end, entry);
        result.contextOk = ctx.ok;
        result.contextMode = ctx.mode;

        var range = rangeOf(el, start, end);
        if (range === null) {
            result.matchKind = 'UNRESOLVED';
            result.reason = 'RANGE_BUILD_FAILED';
            return JSON.stringify(result);
        }
        result.rects = rectListOf(range);

        // 施测点：取"中间那个字符"自身的矩形中心。
        // 为什么不用整个词的 boundingRect 中心：词跨行时 boundingRect 会盖住两行之间的空白，
        // 那个点可能落在别的词上 —— 那样测的就不是"点中这个词"了。
        var mid = start + Math.floor((end - start - 1) / 2);
        var midRange = rangeOf(el, mid, mid + 1);
        if (midRange !== null) {
            var mr = midRange.getBoundingClientRect();
            if (mr.width > 0 && mr.height > 0) {
                result.point = {
                    x: mr.left + mr.width / 2,
                    y: mr.top + mr.height / 2
                };
                result.tapCharIndex = mid;
            }
        }
        if (result.point === null && result.rects.length > 0) {
            result.point = {
                x: result.rects[0].centerX,
                y: result.rects[0].centerY
            };
            result.tapCharIndex = start;
        }
        if (result.point === null) {
            result.matchKind = 'UNRESOLVED';
            result.reason = 'NO_GEOMETRY';
        }
        return JSON.stringify(result);
    }

    /** 空白规范化：压成单空格但保留 U+00A0（NBSP 是词内连接符，不能被抹平）。 */
    function normWs(s) {
        return (s || '').replace(/[^\S\u00a0]+/g, ' ');
    }

    function checkContext(text, start, end, entry) {
        var rcb = entry.rawContextBefore;
        var rca = entry.rawContextAfter;
        if (rcb !== undefined && rcb !== null && rca !== undefined && rca !== null) {
            var beforeOk = rcb === '' || text.substring(Math.max(0, start - rcb.length), start) === rcb;
            var afterOk = rca === '' || text.substring(end, end + rca.length) === rca;
            if (beforeOk && afterOk) {
                return { ok: true, mode: 'RAW' };
            }
        }
        var cb = normWs(entry.contextBefore);
        var ca = normWs(entry.contextAfter);
        var winB = normWs(text.substring(Math.max(0, start - (cb.length * 2 + 8)), start));
        var winA = normWs(text.substring(end, end + (ca.length * 2 + 8)));
        var nBeforeOk = cb === '' || winB.slice(-cb.length) === cb;
        var nAfterOk = ca === '' || winA.slice(0, ca.length) === ca;
        if (nBeforeOk && nAfterOk) {
            return { ok: true, mode: 'NORMALIZED' };
        }
        return { ok: false, mode: 'FAILED' };
    }

    /**
     * 一次算出多个目标的字符级矩形 —— 用于"歧义集"判定。
     * 返回 [{id, matchKind, rects:[...]}]，**判定策略留在 Kotlin 侧**（可脱离设备单测）。
     */
    function oracleRects(entriesJson) {
        var entries = typeof entriesJson === 'string' ? JSON.parse(entriesJson) : entriesJson;
        var out = [];
        for (var i = 0; i < entries.length; i += 1) {
            var located = JSON.parse(locate(entries[i]));
            out.push({
                id: located.id,
                matchKind: located.matchKind,
                reason: located.reason,
                blockIndex: located.blockIndex,
                charStart: located.charStart,
                charEnd: located.charEnd,
                rects: located.rects
            });
        }
        return JSON.stringify(out);
    }

    // ------------------------------------------------------------------ 独立探针：caret

    /**
     * 在给定 CSS 点上问浏览器"这里是正文的哪个字符" —— 这条路径完全绕开装饰与 Readium。
     * 这是"用户真的点到了那一段正文字符吗"的独立测量。
     */
    function caretAt(x, y) {
        var result = {
            supported: false,
            blockIndex: null,
            charOffset: null,
            charText: null
        };
        var range = null;
        if (typeof document.caretRangeFromPoint === 'function') {
            range = document.caretRangeFromPoint(x, y);
            result.supported = true;
        } else if (document.caretPositionFromPoint) {
            var pos = document.caretPositionFromPoint(x, y);
            if (pos) {
                range = document.createRange();
                try {
                    range.setStart(pos.offsetNode, pos.offset);
                    range.setEnd(pos.offsetNode, pos.offset);
                } catch (e) {
                    range = null;
                }
            }
            result.supported = true;
        }
        diagnostics.caretSupported = result.supported;
        if (!range) {
            return JSON.stringify(result);
        }

        var node = range.startContainer;
        var offset = range.startOffset;
        if (!node || node.nodeType !== 3) {
            // 点落在元素上（行首/行尾空隙）：退化为"越过该元素之前的文本长度"。
            if (node && node.nodeType === 1) {
                var els = blocks();
                for (var i = 0; i < els.length; i += 1) {
                    if (els[i] === node || els[i].contains(node)) {
                        result.blockIndex = i;
                        result.charOffset = 0;
                        break;
                    }
                }
            }
            return JSON.stringify(result);
        }

        var text = node.nodeValue || '';
        if (offset < text.length) {
            result.charText = text.charAt(offset);
        }

        // 把 (textNode, offset) 换算成"块内绝对字符偏移"
        var els2 = blocks();
        for (var b = 0; b < els2.length; b += 1) {
            if (!els2[b].contains(node)) {
                continue;
            }
            var walker = document.createTreeWalker(els2[b], NodeFilter.SHOW_TEXT, null, false);
            var acc = 0;
            var n;
            while ((n = walker.nextNode())) {
                if (n === node) {
                    result.blockIndex = b;
                    result.charOffset = acc + offset;
                    break;
                }
                acc += n.nodeValue ? n.nodeValue.length : 0;
            }
            break;
        }
        return JSON.stringify(result);
    }

    // ------------------------------------------------------------------ 视口证据

    function viewportInfo() {
        var se = document.scrollingElement || document.documentElement;
        return JSON.stringify({
            innerWidth: window.innerWidth,
            innerHeight: window.innerHeight,
            devicePixelRatio: window.devicePixelRatio || -1,
            scrollLeft: se ? se.scrollLeft : -1,
            scrollTop: se ? se.scrollTop : -1,
            columnCount: window.getComputedStyle(document.documentElement)
                .getPropertyValue('column-count'),
            blockCount: blocks().length
        });
    }

    diagnostics.installed = true;
    global.__irm005o = {
        version: 1,
        blocks: function () { return JSON.stringify(blockInventory()); },
        locate: locate,
        oracleRects: oracleRects,
        caretAt: caretAt,
        viewportInfo: viewportInfo,
        diagnostics: function () { return JSON.stringify(diagnostics); }
    };
})(typeof window !== 'undefined' ? window : this);
