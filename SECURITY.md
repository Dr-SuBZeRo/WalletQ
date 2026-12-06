# Security Policy

WalletQ handles sensitive personal financial information. Security reports are taken seriously.

## Supported versions

Security fixes are prioritised for the latest stable release and the current development branch.

## Reporting a vulnerability

**Please do not publish exploitable vulnerabilities, private financial data, passwords or backup files in a public issue.**

If GitHub private vulnerability reporting is enabled for this repository, use:

https://github.com/Dr-SuBZeRo/WalletQ/security/advisories/new

Otherwise, contact the developer through the [GitHub profile](https://github.com/Dr-SuBZeRo) and request a private channel for the report.

Include:
- A concise description of the issue.
- Affected WalletQ version, Android version and device context.
- Reproduction steps or a proof of concept that does not expose real user data.
- Potential impact and any suggested mitigation.

Please allow reasonable time for investigation and a fix before public disclosure.

## Scope

Examples of in-scope security concerns include:
- Unauthorised access to another profile's financial records.
- Backup encryption, password handling or restore validation weaknesses.
- Data corruption or unsafe recovery during restore.
- Sensitive data exposure through logs, exported files or Android components.
- Unexpected network transmission of financial data.

Do not submit reports containing real account numbers, transaction histories, backup passwords, signing credentials or private keys.

## Project security principles

WalletQ aims to:
- Store financial data in app-private local storage.
- Avoid advertising, analytics and tracking SDKs.
- Keep core financial workflows offline.
- Use authenticated encryption for complete application backups.
- Require explicit user action for backup export and destructive restore.
