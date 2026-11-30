# FinMana data model v2 (Room v10 + Google Sheets)

Status: approved by the owner on 2026-11-30 ("Làm toàn bộ"). Monthly partitioning of the
transaction ledger (tabs 01–12, one spreadsheet per year) stays.

## Why

`transactions` currently carries the ledger, split parts (child rows via `parentSyncId`),
receivables (`advancedAmount` + free-text `debtParty`), repayments (`reimbursementForSyncId`,
one target only) and payables (fake manual "Thủ công" rows with `debtKind`). Categories are
referenced by name, so a rename rewrites every transaction.

## Target schema (Room v10)

```
accounts            id, sync_id, name, bank, masked_no, is_own
categories          id, sync_id, name, emoji, color, scope(ALL/INCOME/EXPENSE), archived, sort
people              id, sync_id, display_name, aliases (bank spellings, e.g. "NGUYEN VAN MINH")
transactions        id, sync_id, occurred_at, amount, direction(INCOME/EXPENSE), account_id?,
                    category_id? (null when split), note, source_package, source_name,
                    raw_notification, parser, fingerprint, transfer_pair_id?, internal_transfer,
                    deleted, deleted_at, synced, local_revision
transaction_splits  id, sync_id, transaction_id, category_id, amount, note, position
bills               id, sync_id, transaction_id, title, mode(EQUAL/CUSTOM), my_share
debts               id, sync_id, person_id, direction(THEY_OWE/I_OWE),
                    kind(BILL/PAID_FOR_ME/LOAN/ADVANCE), principal, created_at,
                    bill_id?, origin_transaction_id?, split_id?, category_id?, note, deleted
debt_payments       id, sync_id, debt_id, transaction_id? (null = cash), amount, paid_at, note
budgets             id, category_id, limit, period
```

Every syncable table has `sync_id` (stable text id used on Sheets), `synced`, `local_revision`.

### Accounting rules (must equal v9 numbers on the real data)
- Ledger = transactions only (real money movements). Internal transfers excluded from income/expense.
- Personal expense of a transaction = amount − Σ principal of THEY_OWE debts originating from it
  (BILL/ADVANCE), per split when split. PAID_FOR_ME debts count as expense on their own date and
  category (no bank movement). LOAN never counts.
- Any transaction linked through debt_payments is excluded from income/expense for the linked amount
  (remainder stays ordinary income/expense).
- Remaining debt = principal − Σ payments, never negative.

### Migration v9 -> v10 (SQL + Java, with tests)
- categories: keep rows, add sync_id; transactions.category text -> category_id (create missing).
- split child rows -> transaction_splits (+ category_id), then delete child rows; parent keeps
  category_id null.
- advancedAmount>0 rows (parent or part) -> people (split debtParty on "," ";") + debts
  (THEY_OWE, kind BILL if from share-bill parts else ADVANCE). Multi-name legacy party: one debt
  for the combined label (do not invent per-person amounts) – person "Bảo Ngọc, Văn Minh" flagged
  legacy.
- reimbursementForSyncId -> debt_payments(amount = transaction amount or part amount).
- debtKind PAYABLE_PAID_FOR_ME / PAYABLE_LOAN manual rows -> debts (I_OWE), remove the fake
  transaction; their repayments -> debt_payments.
- Verification test: compute income, expense, per-category expense, receivable and payable totals
  with the v9 FinanceCalculator on a fixture and with the v10 calculator after migration: equal.
- Before running on device: copy the DB (adb run-as) to a backup.

## Google Sheets v2 (per year file "FinMana YYYY")
- Tabs 01–12: transaction ledger (Table). Columns keep current order A..; split rows show
  category "Nhiều danh mục"; debt/repayment columns K–M, R become derived/read-only (kept one
  version for compatibility, written from the new model).
- New Table tabs: "Danh mục" (exists, add Mã), "Người", "Tài khoản", "Tách khoản" (exists; switch
  to transaction_splits ids), "Chia bill", "Công nợ", "Thanh toán nợ". Reference columns hold
  sync ids; human-readable name columns use XLOOKUP formulas.
- Open debts at year end are copied to the next year's "Công nợ" with the same sync id.
- First v2 sync: copy the whole spreadsheet as "Backup trước v2 - FinMana YYYY" first.

## Rollout strategy
Phase 1 keeps the legacy columns as the source of truth and adds the v2 tables, filled by an
idempotent projection (`LegacyProjector`) after every write and on startup, so the existing UI
keeps working and v2 numbers can be checked against v9 on real data. Phase 3 switches the UI to
the v2 tables; a later v11 migration drops the legacy columns.

## Phases and agents (opencode, parallel by file ownership; coordinator builds/tests)
1. Data (v10): entities/DAOs/migration/calculator/repository facade keeping current UI APIs.
   - Agent A: entities, DAOs, migration + migration tests (data/** except calculators).
   - Agent B: FinanceCalculator v2, DebtService, SplitService, accounting equivalence tests.
2. Sync v2: Agent C GoogleSheetsSync + planners for new tabs; Agent D repository sync merge.
3. UI: Agent E people screen (rename/merge aliases); Agent F multi-debt repayment allocation +
   account picker for internal transfers; Agent G adapt existing screens to new services.
After each phase: build, unit tests, lint, install on phone, real Sheet sync check, commit, push.
