package com.irm.irm.reader.readium.navigator

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The DOM block offset is a text position, independent of pagination and screen coordinates. */
data class RawWordInteraction(
    val surface: String,
    val resourceHref: String,
    val blockPath: String,
    val blockTextOffset: Int,
    val contextBefore: String,
    val contextAfter: String,
    /**
     * 块在全章**抽取块序列**中的下标（0 起），由 JS 按抽取器同一规则算出。
     *
     * 放在**末尾**且带默认值：既不破坏既有位置参数构造（QA 与 DEV 测试都按位置传前六项），
     * 又让块映射有可唯一对齐的标识（`blockPath` 的 `p[n]` 只是同标签兄弟序号，会错位）。
     * `null` = JS 未产出（旧脚本）；此时回退到按 `blockPath` 解析，仍无法判定则显式失败。
     */
    val blockIndex: Int? = null,
)

/** Readium creates one interface per resource; its Link supplies the href, never EPUB JavaScript. */
class RawWordTapBridge(
    private val resourceHref: String,
    private val pageNonce: String,
    private val onTap: (RawWordInteraction) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onWordTap(raw: String) {
        if (raw.length > 1024) return
        val tap = runCatching {
            val obj = Json.parseToJsonElement(raw).jsonObject
            if (obj["nonce"]?.jsonPrimitive?.content != pageNonce) return
            val surface = obj["surface"]?.jsonPrimitive?.content ?: return
            val path = obj["blockPath"]?.jsonPrimitive?.content ?: return
            val offset = obj["blockTextOffset"]?.jsonPrimitive?.intOrNull ?: return
            // 块索引缺失或为负视为"无法判定块"，保留 null 交由解析层显式失败，不在此静默丢弃。
            val blockIndex = obj["blockIndex"]?.jsonPrimitive?.intOrNull?.takeIf { it >= 0 }
            if (!surface.matches(Regex("[A-Za-z]+(?:['’][A-Za-z]+)?")) ||
                surface.length > 64 || path.length > 256 || offset < 0 || resourceHref.isBlank()
            ) return
            RawWordInteraction(
                surface = surface,
                resourceHref = resourceHref,
                blockPath = path,
                blockTextOffset = offset,
                contextBefore = obj["contextBefore"]?.jsonPrimitive?.content?.takeLast(32).orEmpty(),
                contextAfter = obj["contextAfter"]?.jsonPrimitive?.content?.take(32).orEmpty(),
                blockIndex = blockIndex,
            )
        }.getOrNull() ?: return
        main.post { onTap(tap) }
    }
}

/** Installed after every resource load; a word is never assembled across block elements. */
internal val WORD_TAP_SCRIPT = """
    (function () {
      const nonce = '__IRM_TAP_NONCE__';
      if (document.__irmWordTapNonce === nonce) return 'installed';
      if (document.__irmWordTapHandler)
        document.removeEventListener('click', document.__irmWordTapHandler, true);
      const blockSelector = 'p,li,dt,dd,h1,h2,h3,h4,h5,h6,blockquote,pre,td,th,figcaption,div,body';
      const isLetter = c => !!c && /[A-Za-z]/.test(c);
      const isApostrophe = c => c === "'" || c === '’';
      const isWordChar = (text, at) => isLetter(text[at]) ||
          (isApostrophe(text[at]) && isLetter(text[at - 1]) && isLetter(text[at + 1]));
      const blockOf = node => node.parentElement && node.parentElement.closest(blockSelector);
      // 抽取器（XhtmlChapterExtractor.emitBlocks）只为**有自身内联文本**的块级元素发块，
      // 且按文档序发射。这里复刻同一规则，产出可与之唯一对齐的块索引。
      const isHiddenEl = el => {
        if (el.hasAttribute('hidden')) return true;
        if ((el.getAttribute('aria-hidden') || '').toLowerCase() === 'true') return true;
        const st = (el.getAttribute('style') || '').toLowerCase().replace(/\s+/g, '');
        return st.includes('display:none') || st.includes('visibility:hidden');
      };
      const IGNORABLE = new Set(['script','style','head','meta','link','title','template','noscript']);
      // 一个块元素是否会被抽取器发块：其直接内联文本折叠后非空。
      const hasOwnInlineText = el => {
        for (let n = el.firstChild; n; n = n.nextSibling) {
          if (n.nodeType === 3) { if (n.nodeValue && n.nodeValue.replace(/[\s\u00A0]+/g,' ').trim()) return true; }
          else if (n.nodeType === 1 && !IGNORABLE.has(n.tagName.toLowerCase()) && !isHiddenEl(n)) {
            // 块级子元素不贡献本块文本；其它内联子元素递归查找
            if (!n.matches(blockSelector)) { if (hasOwnInlineText(n)) return true; }
          }
        }
        return false;
      };
      function blockIndexOf(target) {
        const all = document.body ? document.body.querySelectorAll(blockSelector) : [];
        let idx = 0;
        for (let i = 0; i < all.length; i++) {
          const el = all[i];
          if (isHiddenEl(el)) continue;
          if (!hasOwnInlineText(el)) continue;
          if (el === target) return idx;
          idx++;
        }
        return -1;
      }
      function pathOf(element) {
        const parts = [];
        for (let el = element; el && el.nodeType === 1; el = el.parentElement) {
          let n = 1;
          for (let prev = el.previousElementSibling; prev; prev = prev.previousElementSibling)
            if (prev.tagName === el.tagName) n++;
          parts.unshift(el.tagName.toLowerCase() + '[' + n + ']');
        }
        return parts.join('/');
      }
      const handler = function (event) {
        if (event.defaultPrevented || !event.isTrusted ||
            event.target.closest('a,button,input,textarea,select,[contenteditable]')) return;
        const caret = document.caretRangeFromPoint &&
            document.caretRangeFromPoint(event.clientX, event.clientY);
        if (!caret || caret.startContainer.nodeType !== Node.TEXT_NODE) return;
        const block = blockOf(caret.startContainer);
        if (!block) return;
        const walker = document.createTreeWalker(block, NodeFilter.SHOW_TEXT);
        const nodes = [];
        let text = '', clickOffset = -1, node;
        while ((node = walker.nextNode())) {
          if (blockOf(node) !== block) {
            if (text && text[text.length - 1] !== ' ') text += ' ';
            continue;
          }
          if (node === caret.startContainer) clickOffset = text.length + caret.startOffset;
          nodes.push({node: node, start: text.length, end: text.length + node.length});
          text += node.textContent;
        }
        if (clickOffset < 0 || !text) return;
        let index = clickOffset;
        if (!isWordChar(text, index) && isWordChar(text, index - 1)) index--;
        if (!isWordChar(text, index)) return;
        let start = index, end = index + 1;
        while (start > 0 && isWordChar(text, start - 1)) start--;
        while (end < text.length && isWordChar(text, end)) end++;
        const surface = text.slice(start, end);
        if (surface.length > 64) return;
        const first = nodes.find(n => n.start <= start && start < n.end);
        const last = nodes.find(n => n.start < end && end <= n.end);
        if (!first || !last) return;
        const range = document.createRange();
        range.setStart(first.node, start - first.start);
        range.setEnd(last.node, end - last.start);
        const hit = Array.from(range.getClientRects()).some(r =>
            event.clientX >= r.left && event.clientX <= r.right &&
            event.clientY >= r.top && event.clientY <= r.bottom);
        if (!hit) return;
        event.preventDefault();
        event.stopImmediatePropagation();
        irmWordTap.onWordTap(JSON.stringify({
          nonce: nonce,
          surface: surface,
          blockPath: pathOf(block),
          blockIndex: blockIndexOf(block),
          blockTextOffset: start,
          contextBefore: text.slice(Math.max(0, start - 32), start),
          contextAfter: text.slice(end, end + 32)
        }));
      };
      document.addEventListener('click', handler, true);
      document.__irmWordTapHandler = handler;
      document.__irmWordTapNonce = nonce;
      document.__irmWordTapInstalled = true;
      return 'installed';
    })();
""".trimIndent()
