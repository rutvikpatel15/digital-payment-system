import com.sun.source.util.JavacTask;
 import javax.tools.*;
 import java.nio.file.*;
 import java.util.*;
 import java.math.BigDecimal;
 import java.nio.charset.StandardCharsets;
 
 class SourceCheck {
  public static void main(String[] args) throws Exception {
   var compiler=ToolProvider.getSystemJavaCompiler();
   var errors=new DiagnosticCollector<JavaFileObject>();
   try(var paths=Files.walk(Path.of("local-backend/src"));var files=compiler.getStandardFileManager(errors,null,null)){
    var sources=paths.filter(p->p.toString().endsWith(".java")).toList();
    var task=(JavacTask)compiler.getTask(null,files,errors,List.of("-proc:none"),null,files.getJavaFileObjectsFromPaths(sources));
    task.parse();
    if(!errors.getDiagnostics().isEmpty())throw new AssertionError(errors.getDiagnostics());
    System.out.println("Parsed "+sources.size()+" Java files");
    var out=Files.createDirectories(Path.of("local-backend/target/document-check"));
    var src=sources.stream().filter(p->p.endsWith("LocalDocument.java")).findFirst().orElseThrow();
    if(compiler.run(null,null,null,"-d",out.toString(),src.toString())!=0)throw new AssertionError();
    try(var loader=new java.net.URLClassLoader(new java.net.URL[]{out.toUri().toURL()})){
     var method=loader.loadClass("com.rutvik.payment.local.LocalDocument").getDeclaredMethod("render",String.class,UUID.class,String.class,BigDecimal.class);
     method.setAccessible(true);
     var ref=UUID.randomUUID();
     var pdf=new String((byte[])method.invoke(null,"Demo",ref,"COMPLETED",new BigDecimal("123.40")),StandardCharsets.US_ASCII);
     if(!pdf.contains(ref.toString())||!pdf.contains("INR 123.40")||!pdf.startsWith("xref",Integer.parseInt(pdf.split("startxref\n")[1].split("\n")[0])))throw new AssertionError();
     for(int i=1;i<=5;i++)if(!pdf.startsWith(i+" 0 obj",Integer.parseInt(pdf.split("xref\n")[1].split("\n")[i+1].substring(0,10))))throw new AssertionError();
     System.out.println("PDF reference, amount and cross-reference offsets PASS");
    }
   }
  }
 }
 