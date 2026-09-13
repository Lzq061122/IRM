/*
 * IRM-005 R3：可见曝光批量上报（运行在 Readium 的 reflowable WebView 里）。
 *
 * 为什么是 IntersectionObserver + 批量：
 * - 验收项 A2 要求"一次翻页内 ≥1 批，批内条数 = 该页 instrument 词数"，
 *   逐条回调无法证明"批量"，必须做一次聚合。
 * - 装饰节点是 Readium 自己生成的**绝对定位透明覆盖层**（不是正文的一部分），
 *   所以它上面没有布局副作用可测，只能靠 IO 观察它是否进入视口。
 *
 * 注入方式：SpikeActivity 在 PaginationListener.onPageLoaded() 里先注入本文件（IIFE，
 * 只定义 API），再调用 window.__irm005.install()。
 *
 * 与 Readium 的边界：Readium 内部占用的 JS interface 名是 "Android"，
 * 本文件通过 window.__IRM005_BRIDGE_NAME__（由 Kotlin 侧注入）取我们自己的名字，
 * 默认 "IRM005"。
 */
(function (global) {
    'use strict';

    var BRIDGE_NAME = global.__IRM005_BRIDGE_NAME__ || 'IRM005';
    var ATTRIBUTE = 'data-irm-id';
    // 批窗口：把同一个 tick 附近到达的 IO 回调合并成一批。
    var BATCH_WINDOW_MS = 150;
    // 记录一下 observer 是否真的被创建过 —— 用于区分"没有词可见"和"压根没装上"。
    var diagnostics = {
        installed: false,
        observedCount: 0,
        callbacks: 0,
        batchesSent: 0,
        itemsSent: 0,
        bridgeMissingReported: false,
        clickLogInstalled: false,
        lastError: null
    };

    // A1/R4 坐标标定用：捕获阶段记录每次 click 的视口坐标（CSS px）。
    // Readium 的命中测试用的就是 event.clientX/clientY（已反编译 readium-reflowable.js 确认），
    // 所以只要把"我点了哪个屏幕点"换算回"Readium 看到哪个 CSS 点"，换算关系就锁死了。
    var clickLog = [];

    var observer = null;
    var pending = null;
    var flushTimer = null;

    function now() {
        return (global.performance && global.performance.now)
            ? Math.round(global.performance.now())
            : Date.now();
    }

    function bridge() {
        return global[BRIDGE_NAME];
    }

    function elements() {
        return document.querySelectorAll('[' + ATTRIBUTE + ']');
    }

    function flush() {
        flushTimer = null;
        if (!pending || pending.length === 0) {
            return;
        }
        var items = pending;
        pending = null;
        var payload;
        try {
            payload = JSON.stringify({
                v: 1,
                href: location ? location.href : null,
                t: now(),
                items: items
            });
        } catch (e) {
            diagnostics.lastError = 'stringify failed: ' + e.message;
            return;
        }
        var target = bridge();
        if (!target || typeof target.onVisibleBatch !== 'function') {
            // 宁可记账也不要静默丢失：这就是为什么要 diagnostics。
            if (!diagnostics.bridgeMissingReported) {
                diagnostics.bridgeMissingReported = true;
                diagnostics.lastError = 'bridge "' + BRIDGE_NAME + '" missing';
            }
            return;
        }
        try {
            target.onVisibleBatch(payload);
            diagnostics.batchesSent += 1;
            diagnostics.itemsSent += items.length;
        } catch (e) {
            diagnostics.lastError = 'onVisibleBatch threw: ' + e.message;
        }
    }

    function schedule(item) {
        if (!pending) {
            pending = [];
        }
        pending.push(item);
        if (flushTimer === null) {
            flushTimer = setTimeout(flush, BATCH_WINDOW_MS);
        }
    }

    function handleEntries(entries) {
        diagnostics.callbacks += 1;
        try {
            for (var i = 0; i < entries.length; i += 1) {
                var entry = entries[i];
                if (!entry.isIntersecting) {
                    continue;
                }
                var id = entry.target.getAttribute(ATTRIBUTE);
                if (!id) {
                    continue;
                }
                schedule({ id: id, ratio: Number(entry.intersectionRatio.toFixed(3)) });
            }
        } catch (e) {
            diagnostics.lastError = 'handleEntries: ' + e.message;
        }
    }

    function uninstall() {
        if (observer) {
            observer.disconnect();
            observer = null;
        }
        if (flushTimer !== null) {
            clearTimeout(flushTimer);
            flushTimer = null;
        }
        pending = null;
    }

    function install() {
        uninstall();
        var nodes = elements();
        diagnostics.observedCount = nodes.length;
        if (nodes.length === 0) {
            // 关键：区分"没有装饰节点"和"脚本没跑"。
            diagnostics.installed = true;
            return diagnostics.observedCount;
        }
        observer = new IntersectionObserver(handleEntries, {
            root: null,
            rootMargin: '0px',
            threshold: [0]
        });
        for (var i = 0; i < nodes.length; i += 1) {
            observer.observe(nodes[i]);
        }
        diagnostics.installed = true;
        return diagnostics.observedCount;
    }

    function flushNow() {
        if (flushTimer !== null) {
            clearTimeout(flushTimer);
        }
        flush();
    }

    function locatedIds() {
        var nodes = elements();
        var out = [];
        for (var i = 0; i < nodes.length; i += 1) {
            var id = nodes[i].getAttribute(ATTRIBUTE);
            if (id) {
                out.push(id);
            }
        }
        return JSON.stringify(out);
    }

    // 给 A1/R4 用：每个已定位词的视口坐标（CSS px），由 Kotlin 侧换算到屏幕坐标。
    function rects() {
        var nodes = elements();
        var out = [];
        for (var i = 0; i < nodes.length; i += 1) {
            var r = nodes[i].getBoundingClientRect();
            out.push({
                id: nodes[i].getAttribute(ATTRIBUTE),
                left: r.left,
                top: r.top,
                width: r.width,
                height: r.height,
                centerX: r.left + r.width / 2,
                centerY: r.top + r.height / 2
            });
        }
        return JSON.stringify(out);
    }

    function startClickLog() {
        clickLog = [];
        if (!diagnostics.clickLogInstalled) {
            document.addEventListener('click', function (e) {
                clickLog.push({ x: e.clientX, y: e.clientY, t: now() });
            }, true);
            diagnostics.clickLogInstalled = true;
        }
        return clickLog.length;
    }

    function readClickLog() {
        return JSON.stringify(clickLog);
    }

    function clearClickLog() {
        clickLog = [];
        return 0;
    }

    // 视口与 DPR：把 CSS px 换算到屏幕 px 需要它作为**先验猜测**，
    // 最终换算由 startClickLog + 真实点击实测反推，不靠猜。
    function viewport() {
        return JSON.stringify({
            innerWidth: window.innerWidth,
            innerHeight: window.innerHeight,
            devicePixelRatio: window.devicePixelRatio || -1,
            docClientWidth: document.documentElement ? document.documentElement.clientWidth : -1,
            docClientHeight: document.documentElement ? document.documentElement.clientHeight : -1
        });
    }

    // A5 用：正文里的链接（含同文档锚点）坐标。
    function linkRects() {
        var nodes = document.querySelectorAll('a[href]');
        var out = [];
        for (var i = 0; i < nodes.length; i += 1) {
            var r = nodes[i].getBoundingClientRect();
            out.push({
                href: nodes[i].getAttribute('href'),
                text: (nodes[i].textContent || '').slice(0, 40),
                left: r.left,
                top: r.top,
                width: r.width,
                height: r.height,
                centerX: r.left + r.width / 2,
                centerY: r.top + r.height / 2
            });
        }
        return JSON.stringify(out);
    }

    // A4 用：正文流的度量。instrument 前后各取一次比对。
    function layoutMetrics() {
        var body = document.body;
        var html = document.documentElement;
        return JSON.stringify({
            bodyScrollWidth: body ? body.scrollWidth : -1,
            bodyClientWidth: body ? body.clientWidth : -1,
            bodyScrollHeight: body ? body.scrollHeight : -1,
            docScrollWidth: html ? html.scrollWidth : -1,
            docClientWidth: html ? html.clientWidth : -1,
            docScrollHeight: html ? html.scrollHeight : -1,
            docClientHeight: html ? html.clientHeight : -1,
            decorationCount: elements().length,
            textLength: body ? body.textContent.length : -1
        });
    }

    global.__irm005 = {
        version: 1,
        bridgeName: BRIDGE_NAME,
        install: install,
        uninstall: uninstall,
        flushNow: flushNow,
        locatedIds: locatedIds,
        rects: rects,
        startClickLog: startClickLog,
        readClickLog: readClickLog,
        clearClickLog: clearClickLog,
        viewport: viewport,
        linkRects: linkRects,
        layoutMetrics: layoutMetrics,
        diagnostics: function () {
            return JSON.stringify(diagnostics);
        }
    };
})(typeof window !== 'undefined' ? window : this);
