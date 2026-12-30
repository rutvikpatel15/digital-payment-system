import java.nio.file.*;
import java.util.*;
import org.yaml.snakeyaml.*;
import org.yaml.snakeyaml.constructor.SafeConstructor;

class CheckYaml {
    static void require(boolean ok, Object file) {
        if (!ok) throw new IllegalArgumentException("Configuration policy violation in " + file);
    }
    static void inspect(Object node, Path file) {
        if(node instanceof List<?> items) items.forEach(v -> inspect(v,file));
        if(node instanceof Map<?,?> map) {
            if(map.containsKey("uses")) require(map.get("uses").toString()
                .matches("(actions/[a-z-]+@[a-f0-9]{40}|\\./\\.github/actions/verify)"),file);
            map.values().forEach(v -> inspect(v,file));
        }
    }
    public static void main(String[] args) throws Exception {
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        var yaml = new Yaml(new SafeConstructor(options));
        try(var paths = Files.walk(Path.of(".github"))) {
            for(Path file : paths.filter(p -> p.toString().matches(".*\\.ya?ml")).toList()) {
                var doc = (Map<?,?>)yaml.load(Files.readString(file));
                var folder = file.getParent().getFileName().toString();
                if(folder.equals("workflows")) {
                    // SnakeYAML 1.1 also accepts unquoted on as Boolean.TRUE.
                    require(!doc.containsKey(Boolean.TRUE),file);
                    var events=(Map<?,?>)doc.get("on");
                    require(events.keySet().equals(Set.of("workflow_dispatch")),file);
                    var inputs=(Map<?,?>)((Map<?,?>)events.get("workflow_dispatch")).get("inputs");
                    require(Boolean.TRUE.equals(((Map<?,?>)inputs.get("verified_sha")).get("required")),file);
                    require(Map.of("contents","read").equals(doc.get("permissions")),file);
                    var jobs=(Map<?,?>)doc.get("jobs");
                    require(jobs.keySet().equals(Set.of("guard","verify")),file);
                    require("guard".equals(((Map<?,?>)jobs.get("verify")).get("needs")),file);
                    require(jobs.toString().contains("GITHUB_SHA") && jobs.toString().contains("refs/heads/main"),file);
                }
                if(folder.equals("ISSUE_TEMPLATE")) {
                    if(file.endsWith("config.yml")) require(doc.containsKey("blank_issues_enabled"),file);
                    else {
                        require(doc.keySet().containsAll(List.of("name","description","body")),file);
                        var ids=new HashSet<>();
                        for(var field:(List<?>)doc.get("body")){
                            var row=(Map<?,?>)field;
                            require(row.containsKey("attributes") && row.containsKey("type"),file);
                            if(row.containsKey("id"))require(ids.add(row.get("id")),file);
                        }
                    }
                }
                if(file.endsWith("dependabot.yml")){
                    require(Integer.valueOf(2).equals(doc.get("version")),file);
                    for(var entry:(List<?>)doc.get("updates"))
                        require(((Map<?,?>)entry).keySet().containsAll(List.of("package-ecosystem","schedule")),file);
                }
                inspect(doc,file);
                System.out.println("Validated "+file);
            }
        }
        for(String name:List.of("ci","release","performance"))
            require(Files.exists(Path.of(".github/workflows/"+name+".yml")),name);
    }
}
