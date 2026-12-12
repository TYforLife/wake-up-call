# Bugs we fixed, and the check that catches each

CLAUDE.md "Bugs become checks" (Tae, 2026-12-11): every bug we find and fix keeps a test that fails without the fix.
One row per bug, newest first. The last column names the checks as `TestClass` or `TestClass.test name`;
`BugLedgerTest` fails if one is renamed or deleted. Never delete a row or its check to get green.

| Date | What Tae saw | Cause | Check |
| --- | --- | --- | --- |
| 2026-12-12 | "the drag handle in the middle of this screen doesn't work" (the landing) | Every sheet drew a grab handle, but only the trip's sheet dragged: the landing's (Run 18), Set a stop's and the wake sheet's did nothing. A sheet now draws its handle only when it is given a drag, and the landing's likely trip folds to one line. | `SheetDragTest` |
| 2026-12-11 | "After update the app doesn't open..." (found while reproducing it in CI) | Each map built its marks while being drawn the first time, before Google's map had started, and Google throws on a mark made that early. Marks are now made on first use, which is only once the map has started. | `LaunchTest.the app opens on Now` |
