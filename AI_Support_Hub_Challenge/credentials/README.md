# Local Credentials Directory

This directory stores local development credentials and environment variable files for **E-Desk** microservices.

## Security Policy
- **All real credential files in this folder are strictly git-ignored** via `.gitignore` (`credentials/*`, `*.local.env`, `*.local.md`, `*.local.json`).
- Only `README.md` and `*.example` template files are tracked in Git.
- Never rename a secret file to remove `.local` or commit real credentials to version control.

## Structure
- `razorpay.env.example` — Committed template showing required Razorpay environment variables for `core-platform-service`.
- `razorpay.local.env` — Local (git-ignored) Razorpay test/sandbox API keys (`RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`).
- `razorpay-account.local.md` — Local (git-ignored) Razorpay dashboard account reference.
