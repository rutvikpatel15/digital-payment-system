# Only called inside the disposable demo after checking ownership of the listening process.
param([Parameter(Mandatory)][string]$Fixture)
$ErrorActionPreference='Stop'
$root=(Resolve-Path target).Path
if((Split-Path $Fixture) -ne $root -or (Split-Path $Fixture -Leaf) -notmatch '^fixture-[0-9a-f]{32}$' -or
    !$env:EXAMPLE_WALLET -or $env:PAYMENT_FIXTURE_API_PORT -ne $env:SERVER_PORT){throw 'Expected isolated demo'}
$work=(New-Item -ItemType Directory -Path "$Fixture\consumer").FullName
$repo="$work\repo"
$version='0.1.0-SNAPSHOT'
$name="payment-sdk-java-$version"
$location="$repo\com\rutvik\payment\payment-sdk-java\$version"
try {
    # Populate only this SDK coordinate. Other dependencies resolve normally in the empty repository.
    New-Item -ItemType Directory -Path $location -Force | Out-Null
    foreach($ext in 'jar','pom'){Copy-Item -LiteralPath "$root\rehearsal\$name.$ext" -Destination $location}
    $src=(New-Item -ItemType Directory -Path "$work\src\test\java" -Force).FullName
    Copy-Item payment-sdk-java/src/test/java/com/rutvik/payment/sdk/CheckoutExample.java,examples/packaged/PackagedTest.java -Destination $src
    $template=@"
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>example</groupId><artifactId>checkout</artifactId><version>1</version>
  <properties>
    <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
    <maven.compiler.release>21</maven.compiler.release>
  </properties>
  <dependencies>
    <dependency><groupId>com.rutvik.payment</groupId><artifactId>payment-sdk-java</artifactId><version>0.1.0-SNAPSHOT</version></dependency>
    <dependency><groupId>org.junit.jupiter</groupId><artifactId>junit-jupiter</artifactId><version>5.12.2</version><scope>test</scope></dependency>
    <!-- spring -->
  </dependencies>
  <build><plugins>
    <plugin><artifactId>maven-resources-plugin</artifactId><version>3.3.1</version></plugin>
    <plugin><artifactId>maven-compiler-plugin</artifactId><version>3.14.0</version></plugin>
    <plugin><artifactId>maven-surefire-plugin</artifactId><version>3.5.6</version></plugin>
  </plugins></build>
</project>
"@
    foreach($check in 'PackagedTest','ConsumerCheck'){
        if($check -eq 'ConsumerCheck'){
            Copy-Item examples/spring/example/*.java -Destination $src
            $spring=foreach($id in 'spring-boot-starter-web','spring-boot-starter-test'){
                "<dependency><groupId>org.springframework.boot</groupId><artifactId>$id</artifactId><version>3.5.16</version><scope>test</scope></dependency>"
            }
            $template=$template.Replace('<!-- spring -->',($spring -join "`n"))
        }
        Set-Content "$work\pom.xml" $template -Encoding ascii
        Push-Location $work
        try {
            & mvn.cmd -B -ntp -nsu "-Dmaven.repo.local=$repo" "-Dexpected.jar=$location\$name.jar" "-Dtest=$check" test
            if($LASTEXITCODE){throw "$check failed"}
            $result=([xml](Get-Content "target/surefire-reports/TEST-example.$check.xml" -Raw)).testsuite
            $minimum=if($check -eq 'ConsumerCheck'){3}else{1}
            if([int]$result.tests -lt $minimum -or [int]$result.skipped -or [int]$result.errors -or [int]$result.failures){throw "Incomplete $check"}
        } finally {Pop-Location}
    }
} finally {
    if((Resolve-Path -LiteralPath $work).Path -eq "$Fixture\consumer"){
        Remove-Item -LiteralPath $work -Recurse -Force
    }
}
