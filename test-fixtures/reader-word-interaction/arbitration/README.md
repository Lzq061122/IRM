# RWI arbitration QA corpus

The three chapter EPUB, XHTML text, and oracle are authored by QA for this run. All textual fixture material is dedicated under CC0 1.0; the packaging script is project code under Apache-2.0. The existing single chapter fixture and oracle are untouched.

`oracle.json` records independently counted block local `[start,end)` intervals. The apostrophe cases tap letters on **both sides** of straight and curly apostrophes; each tap must produce the entire word. The packaging checker only detects transcription mistakes. The long chapter has 80 numbered paragraphs to create real overflow. A navigation assertion must observe `currentHref` change for chapter movement and a reading position change for page movement or scrolling before it can count a zero lookup result.

Run `python build_epub.py` from this directory to reproduce `qa-arbitration.epub`.
