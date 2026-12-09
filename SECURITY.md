# Security policy

SaldoVault is a personal-finance application. Please report suspected security issues through the repository's **Security → Report a vulnerability** private reporting workflow rather than opening a public issue.

## Reporting

Describe the affected release or commit, the relevant platform, the expected behavior, and the observed behavior. Include only the minimum information needed for maintainers to reproduce the problem safely. Use synthetic wallet records and redact account identifiers, financial transactions, recordings, authentication data, device identifiers, and any other personal information.

Do not publicly post credentials, signing or recovery material, real wallet backups, or sensitive diagnostic logs. Please do not test on other people's devices, accounts, or data.

## Repository and release safety

- Never commit app signing private keys, keystores, key passwords, cloud credentials, tokens, or recovery archives. Public verification certificates and non-secret identifiers may be committed only when needed.
- Use isolated synthetic fixtures and sanitize diagnostic output before checking it into Git or uploading it as an Actions artifact. Git history and public CI artifacts are publicly accessible.
- Keep financial and voice processing on the intended device; never include actual wallet data in CI.
- Review dependency-security updates and code-scanning findings before accepting a change. A passing scan alone is not a release approval.
- Preserve package identity and the established release signer. Do not distribute an APK as a verified release until the repository's documented Android release gates pass against the exact tested revision.
- Review externally contributed code and workflow changes before authorizing CI execution.

A public repository does not give visitors write access to the upstream repository. It does make source code, public branches, logs, and released artifacts visible.
