# Dependency and license review

## Reproduce the inventory

Run in Windows PowerShell at the repository root after [local verification](RELEASE.md). Registry access is needed. Keep inventory files in ignored directories.

```powershell
foreach ($module in 'backend','payment-sdk-java') {
    mvn.cmd -B -ntp -f "$module/pom.xml" org.cyclonedx:cyclonedx-maven-plugin:2.9.1:makeAggregateBom '-DoutputFormat=json' '-DoutputName=phase14' '-DincludeTestScope=false' '-Dcyclonedx.skipAttach=true'
    if ($LASTEXITCODE) { throw "Inventory failed for $module" }
}
npm.cmd --prefix frontend sbom --sbom-format=cyclonedx | Out-File target/sbom14.json -Encoding utf8
npm.cmd --prefix frontend audit --omit=dev
npm.cmd --prefix frontend audit
```

The Maven reports are backend/target/phase14.json and payment-sdk-java/target/phase14.json. These are build inventories. Review the actual shipped files separately. The local reports listed 179 backend, three SDK and 294 npm components. Grouping by group and name showed no parallel versions in the two resolved Java inventories and 14 multiple-version names in npm. Parallel versions need dependency-path review before deduplication.

The SDK depends on Jackson databind and core 2.21.4 and annotations 2.21. JUnit is test scoped. The backend dependency tree also resolved databind 2.21.4. There is no mandatory Spring dependency in the SDK. The frontend declares react-hook-form but no imports were found under frontend/src. Verify optional modes before removal. The lockfile marks glob and whatwg-encoding deprecated.

## Security findings

The Phase 14 npm audit reported nine affected package entries including transitive effects. Two were critical, two high and five moderate. The production-only audit returned zero. Registry results can change. Review [Tinypool](https://github.com/advisories/GHSA-5gmw-xhrv-c9v3), [Vitest mock handling](https://github.com/advisories/GHSA-82fw-gwwq-j7x9) and [parse5](https://github.com/advisories/GHSA-wp8c-jm64-5g84) before accepting untrusted test inputs. Keep Vitest and the coverage provider compatible during remediation. Repeat the full suite and audit after a reviewed update. No automated fix or merge was applied.

A dependency tree and SBOM do not scan JVM vulnerabilities. A current Java advisory scan remains outstanding. [Dependabot](../.github/dependabot.yml) covers Maven, the SDK, npm, Actions and container manifests. Review updates individually.

## Notices

The project uses MIT. Preserve attribution and include the root [license](../LICENSE) with any future distribution. Jackson uses Apache licensing. Review embedded third-party license and NOTICE files before redistributing the executable backend or bundled frontend. The lockfile includes development-only caniuse-lite under CC-BY-4.0 and Lightning CSS under MPL-2.0. Determine which material is actually redistributed. No consolidated third-party notice set has been approved. Inventory metadata alone cannot establish legal clearance.
