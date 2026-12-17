package cl.marin376.etiquetas;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URLEncoder;

/**
 * Clave de acceso de la tienda. Las funciones de Supabase la piden cuando existe el secreto APP_CLAVE
 * (Supabase → Edge Functions → Secrets). Va en la dirección (&acceso=...), igual que en la app web.
 * Java puro (sin Android) para que las pruebas en el PC compilen Api.java; el cuadro para escribirla
 * y el guardado en el equipo están en ClaveDialogo.
 */
public final class Clave {
  public static final String MENSAJE = "Falta la clave de acceso de la tienda o no es correcta. Cierra y vuelve a abrir la app para escribirla.";
  private static volatile String valor = "";
  /** Lo que hay que hacer cuando el servidor rechaza la clave (borrarla del equipo). */
  public static volatile Runnable alRechazar;

  public static void poner(String v) { valor = v == null ? "" : v.trim(); }

  public static boolean falta() { return valor.isEmpty(); }

  /** Agrega la clave guardada a una dirección del servidor. */
  public static String agregar(String url) {
    String v = valor;
    if (v.isEmpty()) return url;
    try { return url + (url.contains("?") ? "&" : "?") + "acceso=" + URLEncoder.encode(v, "UTF-8"); }
    catch (Exception e) { return url; }
  }

  /** Código de respuesta; si el servidor dice que falta la clave (401), la borra y avisa con un error claro. */
  public static int revisar(HttpURLConnection c) throws IOException {
    int code = c.getResponseCode();
    if (code == 401) {
      valor = "";
      Runnable r = alRechazar;
      if (r != null) r.run();
      throw new IOException(MENSAJE);
    }
    return code;
  }
}
