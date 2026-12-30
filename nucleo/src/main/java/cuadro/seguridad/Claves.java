package cuadro.seguridad;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Guarda las contraseñas con PBKDF2, incluido en Java. Formato: iteraciones$sal$resumen. */
final class Claves {
    private static final int ITERACIONES = 600_000;
    private static final int BITS = 256;
    private static final SecureRandom AZAR = new SecureRandom();

    private Claves() {}

    static String proteger(String clave) {
        byte[] sal = new byte[16];
        AZAR.nextBytes(sal);
        Base64.Encoder b64 = Base64.getEncoder();
        return ITERACIONES + "$" + b64.encodeToString(sal) + "$" + b64.encodeToString(resumir(clave, sal, ITERACIONES));
    }

    static boolean coincide(String clave, String guardada) {
        String[] partes = guardada.split("\\$");
        Base64.Decoder b64 = Base64.getDecoder();
        return MessageDigest.isEqual(b64.decode(partes[2]),
                resumir(clave, b64.decode(partes[1]), Integer.parseInt(partes[0])));
    }

    private static byte[] resumir(String clave, byte[] sal, int iteraciones) {
        PBEKeySpec datos = new PBEKeySpec(clave.toCharArray(), sal, iteraciones, BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(datos).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        } finally {
            datos.clearPassword();
        }
    }
}
