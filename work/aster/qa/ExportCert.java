import java.nio.file.*;
import java.security.*;
import java.util.Base64;
public class ExportCert{
 public static void main(String[] args)throws Exception{KeyStore ks=KeyStore.getInstance("PKCS12");try(var in=Files.newInputStream(Path.of(args[0]))){ks.load(in,"fixturepass".toCharArray());}var enc=Base64.getMimeEncoder(64,new byte[]{10});Files.writeString(Path.of(args[1]),"-----BEGIN CERTIFICATE-----\n"+enc.encodeToString(ks.getCertificate("probe").getEncoded())+"\n-----END CERTIFICATE-----\n");Files.writeString(Path.of(args[2]),"-----BEGIN PRIVATE KEY-----\n"+enc.encodeToString(ks.getKey("probe","fixturepass".toCharArray()).getEncoded())+"\n-----END PRIVATE KEY-----\n");}
}
