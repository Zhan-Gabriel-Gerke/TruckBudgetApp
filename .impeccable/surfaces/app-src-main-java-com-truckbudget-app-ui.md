---
version: 1
slug: "app-src-main-java-com-truckbudget-app-ui"
primary_target: "app/src/main/java/com/truckbudget/app/ui"
related_targets: []
---

# Ledger surface (Phase 3 core UI)

Scope: the app's core UI. The home Ledger (transaction feed with account totals), the Accounts screen, and the Add/Edit Transaction sheet. Budgets and Settings follow in Phase 4 and inherit this world.

Mode: Operate. The person records an entry seconds after paying, often on the move, and reviews balances in short sessions.

Task and states: add, edit and delete income, expense and transfer entries; see every active account's live balance; create, edit and archive accounts. States to cover: first launch with no accounts, accounts with no transactions, long notes and names, several currencies, transfers between currencies, validation errors from the repository, light and dark themes, 1.3× font scale.

Constraints: Material 3 governs structure, navigation and interaction (android.md). Brand comes through color roles, the type scale, shapes and motion. Amounts are `Long` minor units formatted by `MoneyParser.format` and parsed by `MoneyParser.parseMinor`. No invented data in production. Preview and screenshot fixtures are labelled synthetic.

## Direction contract

THESIS: The home screen is a ruled cash-book page. Every entry is one ruled line, money in is set in black ink and money out in red ink, and the figures stand in fixed columns. It refuses the category default of a hero total-balance card floating over rounded transaction tiles.

OWN-WORLD: Ledger paper. Light theme: green-grey paper ground, near-black ink, ledger red for outflows, muted rule-green hairlines for row and column rules, and square or near-square corners. Dark theme: green-black ledger board with paper-grey ink, the same red lifted for contrast, and dim rule-green hairlines. Figures are tabular lining numerals in right-aligned columns. Labels are small caps, like column heads. Material components are re-dressed in this vocabulary: the FAB is an ink stamp, the bottom sheet is a ledger slip, chips are ruled tabs.

STORY: The person opens the app and reads, in the ledger head, what each account holds right now. Below it they see the latest entries ruled by day. They tap +, write an entry on the slip in a few seconds, and watch it rule in at the top while the balances above update in place. The numbers are always right because they come from the entries.

FIRST VIEWPORT (phone portrait): A top app bar titled with the ledger name. Then the ledger head: one ruled column per active account, each with a small-caps name, a large tabular balance and the currency code, scrolling sideways past three accounts. Under the head is a double rule, as at the top of a ledger page. Then day sections: a date head on the left, the day's net in the right column, and one rule. Each entry row has the category or "Transfer → account" and an optional note on the left, the account in small type, and the amount in a fixed right column: red with a minus sign for money out, black for money in, rule-green with an arrow for transfers. An ink-stamp + FAB sits at the bottom right above the Material navigation bar (Ledger, Accounts, Budgets, Settings).

FORM: Ruled Cash Book, position 1 on the ordered list (IMPECCABLE'S PICK, chosen by the user over the rolled direction), seed key 3063c8a5. Code-led build. Signature interaction: a new or edited entry rules in, with its hairline drawing left to right and its figures settling. Balances in the head change their digits without moving the column. Under the system's "remove animations" setting this is an instant cut.

FINISH: unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance
