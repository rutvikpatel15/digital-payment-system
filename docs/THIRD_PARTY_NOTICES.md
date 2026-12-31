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

## Review of the 22 unmatched packages

These version-specific declarations come from installed package.json files and local Maven POMs, including parent POMs. They explain what the collector missed. They do not supply the missing copyright texts.

| Components | Declared terms or open question |
| --- | --- |
| agent-base 6.0.2, https-proxy-agent 5.0.1 | MIT, Nathan Rajlich listed as author. Check the actual frontend distribution and retain upstream notices if bundled. |
| webjars-locator-lite 1.1.3 | MIT |
| logback-classic and logback-core 1.5.34 | Parent lists EPL-2.0 and LGPL-2.1-only. Document the elected terms. |
| hibernate-core 6.6.53.Final | LGPL 2.1 or later. Review library replacement, source and modification obligations. |
| SnakeYAML 2.4, HikariCP 6.3.3, jboss-logging 3.6.3.Final, hibernate-commons-annotations 7.0.3.Final, hibernate-validator 8.0.3.Final, jakarta.validation-api 3.0.2 | Apache 2.0 |
| nimbus-jose-jwt 9.37.4, jcip-annotations 1.0-1, flyway-database-postgresql 11.7.2, swagger-ui 5.32.0, jspecify 1.0.0, error_prone_annotations 2.49.0 | Apache 2.0. Check nested UI assets separately. |
| istack-commons-runtime 4.1.2 | Eclipse Distribution License 1.0 |
| antlr4-runtime 4.13.2 | BSD 3-Clause |
| LatencyUtils 2.0.3 | POM declares CC0 public domain dedication |
| jandex 3.2.0 | Apache 2.0 inherited via jandex-parent 3.2.0 and smallrye-build-parent 42. Verify the upstream notice before bundling. |

For each shipped component obtain the matching license and applicable NOTICE or attribution text. Record where the file came from, compare the packaged archive with the inventory and keep review open until all required material is present.
