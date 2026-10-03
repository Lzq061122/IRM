# Reader word interaction QA fixture

This directory is owned by QA. The text, EPUB metadata, oracle and tiny dictionary were written for this test by the IRM QA group; no third-party book, dictionary or font data is included. All textual test data is dedicated under CC0 1.0. The packaging script is project code under Apache-2.0.

`reader-word-interaction.epub` is generated from `chapter.xhtml`, `nav.xhtml`, `content.opf`, `container.xml` and `mimetype` by `build_epub.py`. `oracle.json` was calculated from the literal source text by hand before running any production parser. Offsets use zero-based Unicode code-point positions within each `<p>`'s rendered text, with end exclusive. The checker in `build_epub.py` only guards transcription errors; it does not derive or rewrite the expected values.

Run `python build_epub.py` in this directory to reproduce the EPUB. `sha256` values are printed by the script for local verification. `dictionary.json` is a synthetic lookup fixture, not a licensed production dictionary.

This fixture intentionally has no `greenhouse` token. The last word of block `split-a` and first word of block `split-b` must stay separate. The two `saw` instances in `repeat` have distinct offsets, regardless of page geometry.
