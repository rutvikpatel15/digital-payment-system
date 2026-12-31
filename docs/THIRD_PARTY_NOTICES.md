# Third-party notices and review scope

The [project license](../LICENSE) covers original contributions. Preserve upstream terms for components distributed with the application.

## Direct browser packages

The installed packages below declare MIT. Retain the license texts and all author notices when redistributing bundled code.

| Component | Upstream attribution from installed license |
| --- | --- |
| React and React DOM | Meta Platforms, Inc. and affiliates |
| React Query | 2021–present Tanner Linsley |
| Axios | 2014–present Matt Zabriskie & Collaborators |
| React Router DOM | React Training LLC 2015–2019 |
| Recharts | 2015–present recharts |
| Zod | 2025 Colin McDonnell |

## JVM packages

The standalone SDK resolves Jackson through Maven rather than embedding Jackson classes. Preserve Jackson's Apache 2.0 notices when bundling it. The backend includes Spring and embedded Tomcat under Apache 2.0, PostgreSQL JDBC under BSD-2-Clause and other libraries with distinct terms. Review dual-license choices including Logback, Jakarta components and JNA. Check Hibernate LGPL obligations, Bouncy Castle terms and bundled native libraries independently.

After npm ci and a backend build, run `powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\collect-notices.ps1`. The [collector](../scripts/collect-notices.ps1) copies recognized license and notice texts from production npm packages and nested backend JARs into ignored target/notices/THIRD-PARTY.txt. Compare the separate review-needed.txt against upstream distributions, including files under nonstandard paths. The first run identified 22 packages requiring manual review. Missing recognized files do not imply absence of licensing.

The npm inventory includes modules beyond the production chunks. The [SBOM procedure](DEPENDENCIES.md) also includes development and test dependencies. Review actual distributed bytes and corresponding source requirements before any public release. Generated material is review evidence only. A complete approved redistribution notice bundle is still pending.
