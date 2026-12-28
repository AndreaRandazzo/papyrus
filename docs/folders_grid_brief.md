Redesign the Folders view of "Papyrus", an offline Android document manager (attach the existing Papyrus mockups: Library in Folders view, inside a folder; Teal palette: primary #0F6E66, container #BDEEE6, surface #F6FAF9; Nunito Sans; Phosphor duotone category icons). 412×915, light + dark.

Problem: today each category is a big card (2 per row); with 10+ categories the user scrolls a lot. Make folders look like apps on a phone home screen.

Folders view:
- Grid of 4 folders per row, as many rows as needed (10 categories = 4 + 4 + 2).
- Each folder: a rounded-square tile (~60dp, 16dp radius) in the category's tint (teal, pink, sand, blue, olive, lavender) with its duotone icon centered; the name below, centered, max 2 lines.
- A small red badge on the tile's top-right corner with the number of expired or expiring documents, like an app notification badge; only when there are some.
- "No category" folder last, neutral grey, tray icon.
- Search field and the List / Grid / Folders switch stay on top; "+" button and bottom navigation as today.

Show two variants side by side so I can choose:
A) no document count, just the name (cleaner, like a launcher);
B) a small grey line under the name: "12 documents".

Sample categories: Identity (2), Health (5, 1 expiring), Home (3), Car (4, 1 expired), Work (7), Finance (11), Pets (2), Travel (1), Tickets (0), Insurance (3), School (2), No category (3).

Rules: 48dp touch targets, WCAG AA contrast, Italian names up to 30% longer (Senza categoria, Assicurazioni), text size up to 130% (names wrap to 2 lines, never cut mid-word).

Deliver: Folders view variant A and variant B, light + dark; a close-up of one folder tile with badge; the same screen with extra large text.
