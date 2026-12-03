# Solar Report (Android)

Native Android (Kotlin + Jetpack Compose + Material 3) rewrite of the Solar Production Report & Live Analytics Dashboard.

## Features
- **7 Production Stations** with independent auto-save in Room & DataStore:
  - Stringer & Bussing (M/C-01, M/C-02, M/C-03, NG Strings & ₹ Cell Cost Calculator)
  - Laminator (Lam 1 – Lam 5, Unloading module, Next stage stop)
  - 1 – Glass Loading (Production Qty, Downtime & Reason quick chips)
  - 2nd Glass loading (Downtime, Next stage stops, Output Buffer)
  - 360° Visual inspection (Multi-line Reason chips, Downtime, Break, Buffer)
  - Testing (PP.NO., FG total, Reason chips, Curing inside)
  - Auto framing (M/C: 01 / 02, Downtime, Next stage stop)
- **WhatsApp Production Report Generator** with automatic downtime reason sync, Clipboard Copy, and native Android Share.
- **Downtime Calculator** (`Cycle = 3600 / Target`) with per-hour & full-shift views, manual overrides, and live negative-downtime warnings.
- **Live Analytics Dashboard** with station-adaptive KPI cards, hour-over-hour momentum trend, custom Jetpack Compose Canvas charts, and NG summary.
- **Saved Shifts Archive & Exports**: Auto-archive on Clear / New Shift / Shift Switch, full `.json` backup export/import, `.xlsx` export with embedded OpenXML charts, single-page landscape `.pdf` export, and Android PrintManager support.
