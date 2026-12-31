# Dependency and license review

## Phase 15A results

| Scope | Before | After |
| --- | --- | --- |
| npm audit, including tooling | 9 package entries (2 critical, 2 high, 5 moderate) | 0 |
| npm audit --omit=dev | 0 | 0 |
| Lockfile names with multiple versions | 15 | 5 |
| OSV Maven coordinate matches | 26 of 219 | 11 of 222 |

These are local snapshots. npm counts include transitive effects. An OSV match means that a coordinate appears in advisory data. Establish reachability and impact before classifying a specific deployment. No finding was suppressed.

### Frontend

Vitest, its mocker and coverage provider moved from 3.2.7 to 4.1.12 together. This line accepts Vite 6 and Node 24. jsdom 29.1.1 supports the verified Node 24.12 runtime, whereas jsdom 31 requires a newer Node patch. Use Node 24 LTS for verification. parse5 moved from 7.3.0 to 8.1.1. Tinypool, deprecated glob and whatwg-encoding left the tree. Removed react-hook-form after checking source, both app modes, configuration and tests. Multiple versions remain for lru-cache, js-tokens, magic-string, semver and react-is. Avoid forcing a common version across incompatible ranges.

Review [Vitest migration](https://vitest.dev/guide/migration.html), [mock handling](https://github.com/advisories/GHSA-82fw-gwwq-j7x9), [Tinypool](https://github.com/advisories/GHSA-5gmw-xhrv-c9v3) and [parse5](https://github.com/advisories/GHSA-wp8c-jm64-5g84). Regenerate evidence with npm ci, both audit modes and npm sbom from frontend. The Phase 15A npm CycloneDX report enumerated 245 components including tooling.

### JVM

Spring Boot 3.5.16 and Spring Cloud 2025.0.3 remain in place. Managed overrides update Jackson BOM and standalone databind to 2.23.1, PostgreSQL JDBC to 42.7.15, embedded Tomcat to 10.1.63, Netty to 4.1.142.Final, Log4j 2 to 2.25.6, commons-lang3 to 3.22.0, commons-compress to 1.28.0, snappy-java to 1.1.10.13, lz4-java to 1.17.1 and bcprov-jdk18on to 1.87. Review overrides when adopting a new platform BOM. The SDK retains Jackson as its only direct runtime dependency.

**Remaining matches** cover Boot autoconfigure and actuator autoconfigure, Spring beans, web, WebFlux and MVC, Security core and web, Spring Cloud context, Reactor Core and Kafka clients. No compatible newer maintenance version was established for the complete platform. Review the [Boot matcher advisory](https://github.com/advisories/GHSA-qrf8-rpgm-gx6r) and other access-control findings first. Kafka is optional locally. Assess [broker-specific impact](https://github.com/advisories/GHSA-7xcv-9qfj-9q57) separately from client presence. The [JDBC advisory](https://github.com/advisories/GHSA-j92g-9f8w-j867) no longer matched the resolved driver. No SDK runtime match remained in the observed scan.

## Reproduce from the repository root

```powershell
foreach ($module in 'backend','payment-sdk-java') {
    mvn.cmd -B -ntp -f "$module/pom.xml" org.cyclonedx:cyclonedx-maven-plugin:2.9.1:makeAggregateBom '-DoutputFormat=json' '-DoutputName=audit15' '-DincludeTestScope=true' '-Dcyclonedx.skipAttach=true'
    if ($LASTEXITCODE) { throw "Inventory failed for $module" }
}
node scripts/check-maven-advisories.cjs
npm.cmd --prefix frontend audit
npm.cmd --prefix frontend audit --omit=dev
npm.cmd --prefix frontend sbom --sbom-format=cyclonedx | Out-File target/sbom15.json -Encoding utf8
```

The [scanner](../scripts/check-maven-advisories.cjs) uses curl and the OSV batch API. It sends artifact names, groups and versions from the public dependency inventory, excluding the project group. Run only after reviewing the inventory for private coordinates. It also includes explicitly versioned Maven plugins. Inherited plugins, plugin transitive dependencies, operating systems and containers are outside its scope. Test-inclusive Maven inventories contained 223 backend and 11 SDK components before deduplication. Inspect target/osv15.json for advisory IDs. Matching results return exit code 1. An unavailable service or incomplete response fails the scan. Run this separate review outside the 23 regression gates.

## Dependabot review order

The [configuration](../.github/dependabot.yml) keeps grouped updates separate from manual CI. Snapshot of open proposals on 31 December 2026, in recommended order.

1. [#5](https://github.com/rutvikpatel15/digital-payment-system/pull/5) contains React Query and Axios patches. Rebase the lockfile and rerun browser recovery, audit and coverage.
2. [#4](https://github.com/rutvikpatel15/digital-payment-system/pull/4) has a superseded Jackson update. Split out Maven plugin and JaCoCo updates, then compare artifacts and coverage.
3. [#6](https://github.com/rutvikpatel15/digital-payment-system/pull/6) needs architecture and coverage testing for ArchUnit and plugin changes.
4. [#7](https://github.com/rutvikpatel15/digital-payment-system/pull/7) changes checkout major version. Verify the immutable reference, runner compatibility and SHA guard first.
5. [#3](https://github.com/rutvikpatel15/digital-payment-system/pull/3) changes build and runtime JDKs. Hold pending a separate Java compatibility decision.
6. [#2](https://github.com/rutvikpatel15/digital-payment-system/pull/2) includes PostgreSQL 19 and optional service upgrades. Split and test independently of the PostgreSQL 18 baseline.

See [third-party attribution](THIRD_PARTY_NOTICES.md) before considering redistribution.

## Phase 15B maintenance review

The 11 matched coordinates below map to 16 distinct GitHub advisories from the Phase 15A scan. The [Maven Central repository](https://repo.maven.apache.org/maven2/) version metadata for Boot 3.5, Framework 6.2, Security 6.5, Cloud Context 4.3, Reactor 3.7 and Kafka 3.9 showed no newer public patch on those lines. Retain the tested BOM for now. A newer platform line needs a separate compatibility run. This is neither a support guarantee nor a finding dismissal.

| Matched module | Published advisories | Review before deployment |
| --- | --- | --- |
| spring-boot-autoconfigure 3.5.16 | [GHSA-qrf8-rpgm-gx6r](https://github.com/advisories/GHSA-qrf8-rpgm-gx6r) | Review trailing slash matching in security rules |
| spring-boot-actuator-autoconfigure 3.5.16 | [GHSA-qrf8-rpgm-gx6r](https://github.com/advisories/GHSA-qrf8-rpgm-gx6r) | Review actuator path matching separately |
| spring-beans 6.2.19 | [GHSA-96vf-qc2m-7q49](https://github.com/advisories/GHSA-96vf-qc2m-7q49) | Bound collection binding where accepting form data |
| spring-security-web 6.5.11 | [GHSA-jvvm-h938-83p5](https://github.com/advisories/GHSA-jvvm-h938-83p5), [GHSA-vj7f-9q44-g5xv](https://github.com/advisories/GHSA-vj7f-9q44-g5xv) | Check expression request matchers and comparison sites |
| spring-web 6.2.19 | [GHSA-53cv-4frm-9p27](https://github.com/advisories/GHSA-53cv-4frm-9p27), [GHSA-549f-4rpc-3rw9](https://github.com/advisories/GHSA-549f-4rpc-3rw9) | Review reactive Jetty cookies and escaped errors |
| spring-cloud-context 4.3.3 | [GHSA-9w5v-hq8q-c6h7](https://github.com/advisories/GHSA-9w5v-hq8q-c6h7) | Keep writable environment endpoints disabled |
| spring-webflux 6.2.19 | [GHSA-9qf2-26p9-2q2q](https://github.com/advisories/GHSA-9qf2-26p9-2q2q), [GHSA-j9f9-w8pj-32f8](https://github.com/advisories/GHSA-j9f9-w8pj-32f8), [GHSA-vw3r-pj6g-mjg8](https://github.com/advisories/GHSA-vw3r-pj6g-mjg8) | Inspect functional predicates, SSE and WebSocket handling in the gateway |
| reactor-core 3.7.19 | [GHSA-5jp2-w3vg-5w3x](https://github.com/advisories/GHSA-5jp2-w3vg-5w3x), [GHSA-p9xf-3946-vr35](https://github.com/advisories/GHSA-p9xf-3946-vr35) | Check timed buffers and windows with fair backpressure |
| spring-security-core 6.5.11 | [GHSA-vj7f-9q44-g5xv](https://github.com/advisories/GHSA-vj7f-9q44-g5xv) | Review authentication comparisons |
| spring-webmvc 6.2.19 | [GHSA-cqhh-73qg-8434](https://github.com/advisories/GHSA-cqhh-73qg-8434), [GHSA-j9f9-w8pj-32f8](https://github.com/advisories/GHSA-j9f9-w8pj-32f8), [GHSA-pc63-qcmh-9cmg](https://github.com/advisories/GHSA-pc63-qcmh-9cmg) | Review functional SSE, fragment rendering and XSLT views |
| kafka-clients 3.9.2 | [GHSA-7xcv-9qfj-9q57](https://github.com/advisories/GHSA-7xcv-9qfj-9q57), [GHSA-ppj6-m59w-vr92](https://github.com/advisories/GHSA-ppj6-m59w-vr92) | Review protocol allocation exposure before enabling distributed Kafka use |

The read-only GitHub pull list still showed #2 through #7 open. Follow the review order above. Only the Jackson part of #4 is already covered by the SDK POM. Rebase and check each remaining diff before deciding.
