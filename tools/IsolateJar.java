import java.io.*;
import java.util.*;
import java.util.jar.*;
import java.nio.charset.StandardCharsets;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.*;

public class IsolateJar {
    public static void main(String[] args) throws IOException {
        String prefix = args[2].replace('.', '/');
        Map<String, String> names = new HashMap<>();
        try (JarFile archive = new JarFile(args[0]);
             JarOutputStream output = new JarOutputStream(new FileOutputStream(args[1]))) {
            for (JarEntry entry : Collections.list(archive.entries())) {
                String name = entry.getName();
                if (name.endsWith(".class") && !name.startsWith("META-INF/")) {
                    String internalName = name.substring(0, name.length() - 6);
                    names.put(internalName, prefix + "/" + internalName);
                }
            }
            var remapper = new SimpleRemapper(names);
            for (JarEntry entry : Collections.list(archive.entries())) {
                String name = entry.getName();
                if (entry.isDirectory() || name.toUpperCase(Locale.ROOT).matches(
                        "META-INF/(?:MANIFEST\\.MF|[^/]+\\.(?:SF|RSA|DSA|EC)|SIG-[^/]+)")) {
                    continue;
                }
                byte[] content;
                try (InputStream input = archive.getInputStream(entry)) {
                    content = input.readAllBytes();
                }
                if (name.endsWith(".class") && !name.startsWith("META-INF/")) {
                    var reader = new ClassReader(content);
                    var writer = new ClassWriter(0);
                    reader.accept(new ClassRemapper(writer, remapper), 0);
                    name = names.get(reader.getClassName()) + ".class";
                    content = writer.toByteArray();
                } else if (name.equals("AndroidManifest.xml")) {
                    String manifest = new String(content, StandardCharsets.UTF_8);
                    for (String className : List.of("keiyoushi.source.Generated", "keiyoushi.source.UrlActivity")) {
                        String relocated = names.get(className.replace('.', '/'));
                        if (relocated != null) {
                            manifest = manifest.replace("\"" + className + "\"", "\"" + relocated.replace('/', '.') + "\"");
                        }
                    }
                    manifest = manifest.replace("android:versionCode=\"" + args[3] + "\"", "android:versionCode=\"" + args[4] + "\"");
                    manifest = manifest.replace("android:versionName=\"" + args[5] + "\"", "android:versionName=\"" + args[6] + "\"");
                    content = manifest.getBytes(StandardCharsets.UTF_8);
                }
                output.putNextEntry(new JarEntry(name));
                output.write(content);
                output.closeEntry();
            }
        }
    }
}
