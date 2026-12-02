import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.security.CodeSigner;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.util.HexFormat;
import java.util.Locale;
import java.util.jar.JarFile;

public class VerifyJars {
    public static void main(String[] args) throws Exception {
        String fingerprint = args[0];
        for (int i = 1; i < args.length; i++) {
            try (JarFile jar = new JarFile(Path.of(args[i]).toFile(), true)) {
                var entries = jar.entries();
                while (entries.hasMoreElements()) {
                    var entry = entries.nextElement();
                    if (entry.isDirectory() || entry.getName().toUpperCase(Locale.ROOT).matches(
                            "META-INF/(MANIFEST\\.MF|[^/]+\\.(SF|RSA|DSA|EC)|SIG-[^/]+)")) {
                        continue;
                    }
                    try (InputStream input = jar.getInputStream(entry)) {
                        input.transferTo(OutputStream.nullOutputStream());
                    }
                    CodeSigner[] signers = entry.getCodeSigners();
                    if (signers == null || signers.length != 1) {
                        throw new SecurityException(args[i] + ": unexpected signer for " + entry.getName());
                    }
                    var certificate = (X509Certificate) signers[0].getSignerCertPath().getCertificates().get(0);
                    certificate.checkValidity();
                    byte[] digest = MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded());
                    if (!HexFormat.of().formatHex(digest).equals(fingerprint)) {
                        throw new SecurityException(args[i] + ": signer does not match the repository");
                    }
                }
            }
        }
    }
}
