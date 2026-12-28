Add sub-categories to "Papyrus", an offline Android document manager (attach the existing Papyrus mockups: Folders view variant B, inside a folder, Categories, Document details; Teal palette: primary #0F6E66, container #BDEEE6, surface #F6FAF9; Nunito Sans; Phosphor duotone category icons). 412×915, light + dark.

Idea: a category can contain other categories, as deep as the user wants: Banca › Fineco / Unicredit / Intesa. A category can hold sub-categories and documents at the same time. People who don't need it should barely notice it.

Screens:
1. Inside a folder (Banca): back arrow, title, path at the top ("Library › Banca", each step tappable). First the sub-folders as the same app-icon tiles as the Folders view (4 per row, count, red badge), then "Documents" with the documents directly in Banca. Sort, filters and "+" as today; "+" adds into the open folder.
2. Three levels deep (Banca › Fineco › Carte): the path stays on one line, the middle collapses to "…" when it's long.
3. A folder with only sub-folders, and one with only documents: no empty section is shown.
4. Category picker (bottom sheet), used in Document details, Scan, Share and Import: search field, tree with expand arrows, "No category" first, the selected one checked, "New category here" inside any level. Search results show the path in small grey text ("Banca › Fineco").
5. Document details: the Category field shows the path "Banca › Fineco".
6. Categories tab: the same tree, with total counts; per row a menu: Add inside, Rename and icon, Move to…, Delete.
7. Move to…: the picker, with the category itself and everything under it disabled.
8. Delete dialog for Fineco: "Its 12 documents and 2 sub-categories move to Banca. Nothing is deleted." For a top-level category, its documents go to "No category" and its sub-categories become top-level.

Counts and red badges on a folder include everything below it. A sub-category has its own icon and takes its parent's tint.

Sample data: Banca (31) with Fineco (12), Unicredit (9), Intesa (6) and 4 documents of its own; Fineco with Carte (3) and Estratti conto (7); Casa with Assicurazione (2); Auto with Assicurazione (3), the same name under two parents.

Rules: 48dp touch targets, WCAG AA contrast, Italian labels up to 30% longer (Sottocategorie, Sposta in…, Nuova categoria qui), text size up to 130%, deep trees never push names off the screen.

Deliver: screens 1, 4, 6 and 8 in light + dark, the others in light, plus a close-up of the path and of a tree row.
