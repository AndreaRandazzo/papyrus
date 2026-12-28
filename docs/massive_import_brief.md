Design the "Massive import" flow for "Papyrus", an offline Android document manager (attach the existing Papyrus mockups and the sub-categories mockups; Teal palette: primary #0F6E66, container #BDEEE6, surface #F6FAF9; Nunito Sans; Phosphor icons). 412×915, light + dark.

Idea: someone with hundreds of documents, usually already sorted in folders, brings them all in at once and stays in control: nothing is copied before they have seen where it goes. Papyrus makes copies; the originals stay where they are.

Main path: import a folder
1. Start: "+" offers Add documents, Scan, "Import a folder". A short note: subfolders are included; Android doesn't allow choosing the main Download folder itself, only a folder inside it.
2. Reading the folder: "Found 214 files in 18 folders…", with Cancel.
3. Folders to categories: the folder tree, each row showing the folder, its file count and where it goes: "Fineco → Banca › Fineco" with a chip "New" or "Already in Papyrus". Tapping a row: change category (tree picker), rename the new one, "Put into the parent instead", or Skip this folder. At the top, a choice to include the chosen folder itself as a category. Bottom bar: "8 new categories · 214 files" and Continue.
4. Review files: grouped by destination category, collapsible. Rows with thumbnail, editable title, original file name in grey, checkbox. Long press selects several: Change category, Exclude. Filters on top: All, Duplicates (12), Not supported (3), No category. No expiry date here.
5. Duplicates: marked "Already in Papyrus: Contratto Fineco", excluded by default, can be included again.
6. Importing: progress "86 of 199", current file name, Cancel; a note that they can leave the screen. Leaving shows a thin progress bar in the Library.
7. Summary: "196 imported, 12 duplicates skipped, 3 failed". Failed files listed with the reason and Retry. Actions: Go to Library, Undo import, Delete originals (asks first; only where Android allows it).

Second path: many loose files
8. The same review screen without step 3: Papyrus suggests a category from the file name ("estratto_fineco_03.pdf → Banca › Fineco?"), shown as a suggestion the user accepts one by one or all together. The rest is under "No category", easy to multi-select and assign.

Also: not enough free space (how much is needed and available), cancelled halfway ("86 imported. Keep them or undo?"), empty folder.

Sample data: folder "Documenti Giulia" with Banca/Fineco, Banca/Unicredit, Casa/Bollette/2025, Casa/Bollette/2026, Salute, Università, and 9 loose files.

Rules: 48dp touch targets, WCAG AA contrast, Italian labels up to 30% longer (Importa una cartella, Già in Papyrus, Elimina gli originali), text size up to 130%, comfortable with 500 files.

Deliver: screens 3, 4, 6 and 7 in light + dark, the others in light, plus a close-up of a folder row with its destination.
