import com.sun.source.util.JavacTask;
import javax.tools.*;
import java.nio.file.*;
import java.util.*;

/** Syntax-only pass without Android dependencies. Android compilation is a separate gate. */
public class CheckJavaSyntax {
    public static void main(String[] args) throws Exception {
        var compiler=ToolProvider.getSystemJavaCompiler();
        var diagnostics=new DiagnosticCollector<JavaFileObject>();
        try(var files=compiler.getStandardFileManager(diagnostics,null,null);
            var stream=Files.walk(Path.of("app/src/main/java"))) {
            var paths=stream.filter(p->p.toString().endsWith(".java")).toList();
            var task=(JavacTask)compiler.getTask(null,files,diagnostics,List.of("-source","17","-proc:none"),
                    null,files.getJavaFileObjectsFromPaths(paths));
            task.parse();
            boolean error=false;
            for(var d:diagnostics.getDiagnostics()) if(d.getKind()==Diagnostic.Kind.ERROR){System.err.println(d);error=true;}
            if(error)System.exit(1);
            System.out.println(paths.size()+" Android Java files parsed. Type checking requires the Android SDK.");
        }
    }
}
