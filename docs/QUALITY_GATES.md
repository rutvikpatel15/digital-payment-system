# Quality gates

[verify-before-ci.ps1](../scripts/verify-before-ci.ps1) runs a fail-fast pipeline. A failure exits nonzero. NOT RUN indicates a blocked check. Re-run after correction. The launcher supports stricter percentages, for example `.\verify-before-ci.bat -BackendMinimum 95 -SdkMinimum 95`. Both defaults and minimum accepted values are 90. Ratios are compared before rounding.

| Gate | Evidence |
|---|---|
| Toolchain | JDK and Maven runtime Java 21, Maven 3.9.x, Node.js 24, npm and PostgreSQL 18 |
| Repository | Git whitespace checks, Markdown targets and anchors, image paths, selected credential patterns, PowerShell parsing and BAT structure |
| Isolated backend | Maven verify, Flyway evidence for both databases, fresh Surefire XML, posting, payment, webhook, concurrency and architecture checks |
| Standalone SDK | Maven verify, JAR, mock HTTP and live fixture tests including checkout, OpenAPI and signed callbacks |
| Consumer | Separate disposable demo with smoke and Spring example checks |
| Coverage | Aggregate backend and standalone SDK line thresholds. Branch, method and class ratios are diagnostic |
| Frontend | Locked npm install, existing TypeScript lint, React tests and TypeScript plus Vite production bundle with nonempty assets |
| Automation | Safe YAML parsing through the application's SnakeYAML dependency, manual-only workflow policy and mock dispatch tests |

The regression floor is 141 Java tests including SDK and 26 React tests. Spring example checks run separately. Update floors only with an intentional reviewed suite change. See [concurrency evidence](CONCURRENCY.md). Never weaken a test assertion to make a gate pass.

## Evidence

Read target/quality/summary.md and target/quality/tests.csv. Coverage XML and HTML remain in backend/coverage-report/target/site/jacoco-aggregate and payment-sdk-java/target/site/jacoco. Individual backend modules also emit target/site/jacoco. The frontend has no configured Vitest coverage provider. Test counts and bundle bytes do not imply frontend coverage.

Local checks validate repository-relative links. External websites are excluded from mandatory gates. Mermaid fence and declaration checks run locally. Set MERMAID_CLI to an installed renderer executable for rendering where available. The credential scan is heuristic. Review changes manually and never distribute logs or raw test XML containing environment values.

## Tooling decisions

Use existing compiler diagnostics, JUnit architecture checks, Maven verification and TypeScript first. Checkstyle would need a baseline for existing mixed formatting. PMD and SpotBugs require an evaluated Java 21 ruleset, triage and measured build cost before enabling enforcement. No new static analysis plugin or coverage exclusion was introduced.
