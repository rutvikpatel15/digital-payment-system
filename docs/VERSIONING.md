# Version policy

The backend reactor and private frontend currently declare 1.0.0. Propose **1.0.0** as the first stable simulator release after the [release checklist](RELEASE_CHECKLIST.md). A POM version alone establishes no release. The SDK has its own compatibility boundary. Its development version remains **0.1.0-SNAPSHOT**. Propose **0.1.0-rc.1** for review before 0.1.0. The rehearsal deliberately retains actual development coordinates.

| Change | Application and SDK policy |
| --- | --- |
| Patch | Compatible correction, security fix or documentation correction |
| Minor | Compatible endpoint, optional capability or public client method |
| Major | Removed endpoint, required field, changed money semantics, broken Java descriptor or raised minimum JDK |

Before SDK 1.0, signal breaking changes with a minor bump and migration instructions. Preserve the v1 HTTP contract across app patches. Treat record component order, exception behavior, retry semantics and webhook signing inputs as public contracts. Deprecate in docs and Java annotations, provide an alternative and keep it through at least one minor cycle before an eligible breaking release. Urgent security exceptions require an explicit migration notice.

Cut candidates from reviewed commits. Pin final dependencies, change only the releasing component, update examples, fixture expectations and artifact names together, then repeat the isolated gate and downstream consumer tests. Advance the candidate number for any change. After approval, remove the prerelease suffix and verify the final bytes again. Never overwrite a published coordinate. Move subsequent development to the next intended SNAPSHOT. No tag or publication is part of this process.
