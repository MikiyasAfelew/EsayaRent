# Secret Rotation Record

This file tracks credential rotations and revocations without storing any secret values.

## 2026-12-20 — Chapa Test Secret Key (`CHAPA_SECRET_KEY`, Issue #8)

- **Reason:** Previous Chapa Test Mode secret key was exposed in earlier repository history.
- **Action taken:**
  - Generated a new Chapa Test Mode secret key.
  - Updated the Cloudflare Worker secret `CHAPA_SECRET_KEY` with the new key.
  - Requested revocation of the old exposed test key via Chapa Support (reference `HCNcenat8vzh`, business name `RentEasy`).
- **Status:** New key is active. Old key revocation is requested and pending confirmation from Chapa Support.
- **Notes:** No secret values are stored in this document or in source code.
