Design a "People" feature for "Papyrus", an offline Android document manager (attach the existing Papyrus mockups and style sheet; Teal palette: primary #0F6E66, container #BDEEE6, surface #F6FAF9; Nunito Sans; Phosphor icons). 412×915, light + dark.

Idea: a household keeps everyone's documents in one app. The user creates people (just a name, no account, no email, no photo upload): e.g. Mario, Luca, Andrea. Each document can belong to one person, or to nobody = shared ("Everyone"), like the house insurance.

Screens:
1. Library with a people row at the top, under the search field: horizontal avatars (colored circle with the initial, name below), first "Everyone", last a small "+" to add a person. Tapping Mario shows only Mario's documents; the selected avatar has a teal ring. Works with List, Grid and Folders views.
2. Document rows/tiles: a small avatar (initial in a colored circle, ~20dp) shows whose document it is; nothing for shared ones.
3. Document details: a "Person" field like "Category": dropdown with avatars, "Everyone (shared)" first.
4. Manage people (from Settings or the "+"): list with avatar, name, document count; add, rename, change color (6 tints), delete (asks: their documents become shared, nothing is deleted).
5. Empty state for a person with no documents: "No documents for Luca yet" + "Add documents" (adds them to Luca).
6. Expiry notification example: "Mario's ID card expires in 7 days".

Sample data: Mario (ID card, passport, driving licence), Luca (school report, vaccination card), Andrea (payslip, gym receipt), shared (house insurance, rental contract).

Rules: 48dp touch targets, WCAG AA contrast, Italian labels up to 30% longer (Persone, Tutti, Condiviso), up to 8 people in the row (scrolls horizontally).

Deliver: screens 1–5, light + dark, plus a close-up of the people row and of a document row with avatar.
