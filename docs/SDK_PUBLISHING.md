# Standalone SDK distribution

The [module POM](../payment-sdk-java/pom.xml) has no parent, reactor dependency or Spring dependency. Jackson databind is a compile dependency because the HTTP codec needs it at runtime. JUnit is test scoped. The distribution profile attaches Java sources and Java 21 API docs and fixes ZIP timestamps. It has no deploy goal or repository credentials.

From the root, run `mvn.cmd -B -ntp -f payment-sdk-java/pom.xml -Pdistribution clean package`. This runs the standalone suite. The live tests need the [isolated release procedure](RELEASE.md). The local POM declares MIT, Rutvik Dhami and the repository SCM. HEAD refers to development. Check the immutable release revision at candidate cut.

## Before any external publication

1. Verify publishing rights in the [Central namespace portal](https://central.sonatype.org/register/namespace/). Ownership of com.rutvik.payment has not been established. If a different group is needed, update coordinates, consumer checks, example dependencies and migration guidance before distributing.
2. Review [Central requirements](https://central.sonatype.org/publish/requirements/) against the final non-snapshot POM, binary, sources, Javadoc, license, dependency notices and SCM. Review public Java signatures against the last accepted API and compile a downstream client.
3. Obtain separate maintainer authorization for signing and publishing. Establish custody, public key distribution and revocation procedures. Central requires detached signatures and its own checksum set. Local SHA-256 evidence alone is insufficient.
4. Only then consider a separately controlled [Central Portal plugin](https://central.sonatype.org/publish/publish-portal-maven-plugin/) configuration, with manual approval before publication. Keep credentials out of Git and logs. Verify public resolution in a clean consumer after any future authorized release.

No namespace, signing key, token, live publication or Maven Central availability is asserted.
