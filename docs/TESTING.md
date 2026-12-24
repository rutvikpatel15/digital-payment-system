# Verification
 
 Run scripts/check-resume.ps1 in Windows PowerShell to simulate missing role passwords and a subsequent rerun in an isolated directory. From backend run java scripts/SourceCheck.java with JDK 21 to parse the local Java sources and compile and exercise the PDF renderer. Neither check requires database access.
 
 Run setup-local.bat then test-local.bat. Use verify-all-local.bat when both processes are running. The wrapper checks the test database, Maven, frontend build, type checking and Vitest, then checks main database access and HTTP availability. It does not automate the browser journey. Read [test evidence](../TEST_REPORT.md) and [performance methodology](../PERFORMANCE_REPORT.md).
 
The verification script also signs in with the seeded customer or prompts for an existing local customer. It checks identity, profile, two forbidden responses, wallet reconciliation and logout. Run against the running local stack after setup. Avoid using an administrator account for this check.
