package cl.marin376.precios;

import android.util.JsonReader;
import android.util.JsonToken;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Conexión con el servidor del local (el mismo que usa la app web). Solo lectura. */
public final class Api {
  private Api() {}

  /**
   * Baja el catálogo. Primero pide la acción liviana "catalogo_etiquetas" (solo sku, nombre,
   * precio, código). Si el servidor todavía no la tiene:
   *  - Marín 376 responde igual con el catálogo completo (se aprovecha esa misma respuesta).
   *  - Argomedo 455 responde un mensaje sin productos → se pide el catálogo completo.
   * Se lee "en streaming": del catálogo completo solo se guardan esos 4 datos y se salta todo lo
   * demás (ventas, pendientes…) sin cargarlo en memoria.
   */
  public static List<Producto> catalogo(Local l) throws Exception {
    List<Producto> p = leerCatalogo(l.url + "?action=catalogo_etiquetas");
    if (p == null) p = leerCatalogo(l.url);
    if (p == null) throw new IOException("El servidor no envió productos");
    return p;
  }

  // ---------------------------------------------------------------- catálogo liviano y por cambios
  // El servidor (acciones catalogo_etiquetas / categorias_etiquetas / buscar_etiquetas / ficha_etiqueta) responde con
  // "lite" como PRIMERA clave. Un servidor viejo no conoce esas acciones y devuelve el catálogo completo: si la primera
  // clave no es "lite" se corta la lectura sin bajarlo y se devuelve null (la app usa entonces el camino de antes).

  /** Lo que devuelve catalogo_etiquetas: completo, o solo lo que cambió desde el número guardado. */
  public static final class Lite {
    public boolean completo;
    public long cursor = -1;
    public List<Producto> productos = new ArrayList<>();
    public List<String> borrados = new ArrayList<>();
  }

  private interface LectorLite<T> { T leer(JsonReader r) throws Exception; }

  private static <T> T leerLite(String url, int lecturaMs, LectorLite<T> lector) throws Exception {
    HttpURLConnection c = abrir(url, lecturaMs);
    try (JsonReader r = new JsonReader(new InputStreamReader(cuerpo(c), "UTF-8"))) {
      r.beginObject();
      if (!r.hasNext() || !"lite".equals(r.nextName())) return null;   // servidor sin las acciones nuevas
      r.skipValue();
      return lector.leer(r);
    } finally {
      c.disconnect();
    }
  }

  /**
   * Productos de las categorías elegidas (cats = null: todas). Con desde = N solo lo que cambió después de N.
   * null si el servidor todavía no tiene la acción.
   */
  public static Lite catalogoLiviano(Local l, List<String> cats, Long desde) throws Exception {
    StringBuilder u = new StringBuilder(l.url).append("?action=catalogo_etiquetas");
    if (desde != null) u.append("&desde=").append(desde);
    if (cats != null) u.append("&cats=").append(URLEncoder.encode(new JSONArray(cats).toString(), "UTF-8"));
    return leerLite(u.toString(), 120000, r -> {
      Lite out = new Lite();
      boolean ok = true;
      String error = null;
      while (r.hasNext()) {
        String k = r.nextName();
        if ("completo".equals(k)) out.completo = r.nextBoolean();
        else if ("cursor".equals(k)) { if (r.peek() == JsonToken.NULL) { r.nextNull(); } else out.cursor = r.nextLong(); }
        else if ("ok".equals(k)) ok = r.nextBoolean();
        else if ("error".equals(k)) error = texto(r);
        else if ("productos".equals(k)) {
          r.beginArray();
          while (r.hasNext()) { Producto p = fila(r); if (!p.sku.isEmpty() && !p.nombre.isEmpty()) out.productos.add(p); }
          r.endArray();
        } else if ("borrados".equals(k)) {
          r.beginArray();
          while (r.hasNext()) out.borrados.add(texto(r));
          r.endArray();
        } else r.skipValue();
      }
      if (!ok) throw new Exception(error == null || error.isEmpty() ? "El servidor no pudo dar los productos" : error);
      return out;
    });
  }

  /** Nombres de todas las categorías de Loyverse del local (para elegir cuáles guardar). null si el servidor no la tiene. */
  public static List<String> categorias(Local l) throws Exception {
    return leerLite(l.url + "?action=categorias_etiquetas", 30000, r -> {
      List<String> out = new ArrayList<>();
      while (r.hasNext()) {
        String k = r.nextName();
        if ("categorias".equals(k)) {
          r.beginArray();
          while (r.hasNext()) {
            r.beginArray();
            String n = r.hasNext() ? texto(r) : "";
            while (r.hasNext()) r.skipValue();
            r.endArray();
            if (!n.isEmpty()) out.add(n);
          }
          r.endArray();
        } else r.skipValue();
      }
      return out;
    });
  }

  /** Busca en TODAS las categorías (nombre sin importar acentos, SKU o código); hasta 40. null si el servidor no la tiene. */
  public static List<Producto> buscar(Local l, String q) throws Exception {
    return leerLite(l.url + "?action=buscar_etiquetas&q=" + URLEncoder.encode(q, "UTF-8"), 30000, r -> {
      List<Producto> out = new ArrayList<>();
      while (r.hasNext()) {
        String k = r.nextName();
        if ("productos".equals(k)) {
          r.beginArray();
          while (r.hasNext()) { Producto p = fila(r); if (!p.sku.isEmpty() && !p.nombre.isEmpty()) out.add(p); }
          r.endArray();
        } else r.skipValue();
      }
      return out;
    });
  }

  /** buscar(), y si el servidor es viejo, el catálogo completo filtrado (solo para comprobaciones raras). */
  public static List<Producto> buscarOCatalogo(Local l, String q) throws Exception {
    List<Producto> r = buscar(l, q);
    return r != null ? r : catalogo(l);
  }

  private static HttpURLConnection abrir(String url, int lecturaMs) throws IOException {
    // Marca de la app: el servidor cuenta aparte lo que usa esta app (uso_diario, app "etiquetas").
    // forceFunctionRegion: la base está en São Paulo; sin esto la función corre en EE. UU. y el catálogo tarda 5-10 s en vez de ~1 s
    // (igual que la app web). Todo pedido pasa por aquí.
    url += (url.contains("?") ? "&" : "?") + "app=etiquetas&forceFunctionRegion=sa-east-1";
    url = Clave.agregar(url);   // clave de acceso de la tienda (si hay una guardada)
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    c.setConnectTimeout(15000);
    c.setReadTimeout(lecturaMs);
    return c;
  }

  private static InputStream cuerpo(HttpURLConnection c) throws IOException {
    int code = Clave.revisar(c);
    if (code >= 400) throw new IOException("El servidor respondió " + code);
    // Android ya pide y descomprime gzip solo (menos datos por la red del local).
    return new BufferedInputStream(c.getInputStream(), 32768);
  }

  /** null si la respuesta no trae productos en ninguno de los dos formatos. */
  private static List<Producto> leerCatalogo(String url) throws Exception {
    HttpURLConnection c = abrir(url, 120000);
    try (JsonReader r = new JsonReader(new InputStreamReader(cuerpo(c), "UTF-8"))) {
      return parsear(r);
    } finally {
      c.disconnect();
    }
  }

  /**
   * Lee {productos:[[sku,nombre,precio,barcode,categoria,imagen],…]} o {items:{rows:{sku:{…}}}}.
   * null si no hay ninguno. En el catálogo completo la categoría viene en "cat" (Argomedo, donde
   * "prov" es el proveedor) o en "prov" (Marín, donde "prov" ya es la categoría de Loyverse).
   */
  static List<Producto> parsear(JsonReader r) throws IOException {
    List<Producto> out = null;
    r.beginObject();
    while (r.hasNext()) {
      String k = r.nextName();
      if ("productos".equals(k) && r.peek() == JsonToken.BEGIN_ARRAY) {
        out = new ArrayList<>();
        r.beginArray();
        while (r.hasNext()) {
          Producto p = fila(r);
          if (!p.sku.isEmpty() && !p.nombre.isEmpty()) out.add(p);
        }
        r.endArray();
      } else if ("items".equals(k) && r.peek() == JsonToken.BEGIN_OBJECT) {
        r.beginObject();
        while (r.hasNext()) {
          if ("rows".equals(r.nextName()) && r.peek() == JsonToken.BEGIN_OBJECT) {
            out = new ArrayList<>();
            r.beginObject();
            while (r.hasNext()) {
              String sku = r.nextName();
              Producto p = new Producto();
              p.sku = sku;
              String prov = "", cat = null;
              r.beginObject();
              while (r.hasNext()) {
                String f = r.nextName();
                if ("ref".equals(f)) p.sku = texto(r);
                else if ("nombre".equals(f)) p.nombre = texto(r);
                else if ("precio".equals(f)) p.precio = entero(r);
                else if ("barcode".equals(f)) p.barcode = texto(r);
                else if ("imagen".equals(f)) p.imagen = texto(r);
                else if ("coste".equals(f)) p.costo = entero(r);
                else if ("cat".equals(f)) cat = texto(r);
                else if ("prov".equals(f)) prov = texto(r);
                else r.skipValue();
              }
              r.endObject();
              p.categoria = cat != null ? cat : prov;
              if (!p.sku.isEmpty() && !p.nombre.isEmpty()) out.add(p);
            }
            r.endObject();
          } else r.skipValue();
        }
        r.endObject();
      } else r.skipValue();
    }
    r.endObject();
    return out;
  }

  /** [sku, nombre, precio, barcode, categoria?, imagen?, costo?] — mismo formato que el archivo guardado. */
  static Producto fila(JsonReader r) throws IOException {
    r.beginArray();
    Producto p = new Producto();
    p.sku = texto(r);
    p.nombre = texto(r);
    p.precio = r.hasNext() ? entero(r) : 0;
    p.barcode = r.hasNext() ? texto(r) : "";
    p.categoria = r.hasNext() ? texto(r) : "";
    p.imagen = r.hasNext() ? texto(r) : "";
    p.costo = r.hasNext() ? entero(r) : 0;
    while (r.hasNext()) r.skipValue();
    r.endArray();
    return p;
  }

  static String texto(JsonReader r) throws IOException {
    JsonToken t = r.peek();
    if (t == JsonToken.NULL) { r.nextNull(); return ""; }
    if (t == JsonToken.STRING || t == JsonToken.NUMBER) return r.nextString().trim();
    r.skipValue();
    return "";
  }

  static int entero(JsonReader r) throws IOException {
    JsonToken t = r.peek();
    if (t == JsonToken.NUMBER) return (int) Math.round(r.nextDouble());
    if (t == JsonToken.STRING) { try { return (int) Math.round(Double.parseDouble(r.nextString())); } catch (NumberFormatException e) { return 0; } }
    r.skipValue();
    return 0;
  }

  /**
   * Guarda un código de barras nuevo (mismo endpoint que la app web: editar_codigo_barras). El
   * servidor lo graba en Loyverse y rechaza códigos que ya use otro producto.
   */
  public static void guardarCodigo(Local l, String sku, String codigo) throws Exception {
    HttpURLConnection c = abrir(l.url, 60000);
    try {
      c.setRequestMethod("POST");
      c.setDoOutput(true);
      c.setRequestProperty("Content-Type", "application/json");
      JSONObject payload = new JSONObject().put("sku", sku).put("barcode", codigo).put("responsable", "App Precios");
      byte[] body = new JSONObject().put("action", "editar_codigo_barras").put("payload", payload).toString().getBytes("UTF-8");
      try (java.io.OutputStream os = c.getOutputStream()) { os.write(body); }
      InputStream in = Clave.revisar(c) >= 400 ? c.getErrorStream() : c.getInputStream();
      ByteArrayOutputStream o = new ByteArrayOutputStream();
      if (in != null) {
        byte[] b = new byte[4096];
        int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
        in.close();
      }
      JSONObject j;
      try { j = new JSONObject(o.toString("UTF-8")); } catch (Exception e) { throw new IOException("El servidor no respondió bien"); }
      if (!j.optBoolean("ok", false)) throw new Exception(j.optString("error", "No se pudo guardar el código"));
    } finally {
      c.disconnect();
    }
  }

  /** Lee una respuesta JSON (también la de error) del servidor. */
  private static JSONObject leerJson(HttpURLConnection c) throws Exception {
    InputStream in = Clave.revisar(c) >= 400 ? c.getErrorStream() : c.getInputStream();
    ByteArrayOutputStream o = new ByteArrayOutputStream();
    if (in != null) {
      byte[] b = new byte[4096];
      int n;
      while ((n = in.read(b)) > 0) o.write(b, 0, n);
      in.close();
    }
    try { return new JSONObject(o.toString("UTF-8")); } catch (Exception e) { throw new IOException("El servidor no respondió bien"); }
  }

  /** Categorías e impuestos de Loyverse (mismo endpoint que "Crear producto" de la web). */
  public static JSONObject catalogoCrear(Local l) throws Exception {
    HttpURLConnection c = abrir(l.url + "?action=catalogo_crear", 30000);
    try {
      JSONObject j = leerJson(c);
      if (!j.optBoolean("ok", false)) throw new Exception(j.optString("error", "No se pudieron leer las categorías"));
      return j;
    } finally {
      c.disconnect();
    }
  }

  /** Crea el producto en Loyverse (POST crear_producto, mismo payload que la web). Devuelve la respuesta completa. */
  public static JSONObject crearProducto(Local l, JSONObject payload) throws Exception {
    HttpURLConnection c = abrir(l.url, 60000);
    try {
      c.setRequestMethod("POST");
      c.setDoOutput(true);
      c.setRequestProperty("Content-Type", "application/json");
      byte[] body = new JSONObject().put("action", "crear_producto").put("payload", payload).toString().getBytes("UTF-8");
      try (java.io.OutputStream os = c.getOutputStream()) { os.write(body); }
      JSONObject j = leerJson(c);
      if (!j.optBoolean("ok", false) || j.optJSONObject("producto") == null)
        throw new Exception(j.optString("error", "No se pudo crear el producto"));
      return j;
    } finally {
      c.disconnect();
    }
  }

  /**
   * Cambia precio y/o costo (POST editar_precio, el mismo de la Ficha de producto de la web): el
   * servidor lo graba en Loyverse y en el historial de precios. null = no se cambia ese dato.
   * Devuelve la respuesta ({ok, precio, costo, sinCambios?, advertencia?}).
   */
  public static JSONObject editarPrecio(Local l, String sku, Integer precio, Integer costo) throws Exception {
    HttpURLConnection c = abrir(l.url, 60000);
    try {
      c.setRequestMethod("POST");
      c.setDoOutput(true);
      c.setRequestProperty("Content-Type", "application/json");
      JSONObject payload = new JSONObject().put("sku", sku).put("responsable", "App Precios");
      if (precio != null) payload.put("precio", precio.intValue());
      if (costo != null) payload.put("costo", costo.intValue());
      byte[] body = new JSONObject().put("action", "editar_precio").put("payload", payload).toString().getBytes("UTF-8");
      try (java.io.OutputStream os = c.getOutputStream()) { os.write(body); }
      JSONObject j = leerJson(c);
      if (!j.optBoolean("ok", false)) throw new Exception(j.optString("error", "No se pudo guardar el precio"));
      return j;
    } finally {
      c.disconnect();
    }
  }

  /**
   * Cambia el nombre del artículo (POST editar_producto, el mismo de la Ficha de producto de la
   * web; solo se manda el nombre, así que no toca categoría, proveedor ni nada más).
   */
  public static void editarNombre(Local l, String sku, String nombre) throws Exception {
    HttpURLConnection c = abrir(l.url, 60000);
    try {
      c.setRequestMethod("POST");
      c.setDoOutput(true);
      c.setRequestProperty("Content-Type", "application/json");
      JSONObject payload = new JSONObject().put("sku", sku).put("nombre", nombre).put("responsable", "App Precios");
      byte[] body = new JSONObject().put("action", "editar_producto").put("payload", payload).toString().getBytes("UTF-8");
      try (java.io.OutputStream os = c.getOutputStream()) { os.write(body); }
      JSONObject j = leerJson(c);
      if (!j.optBoolean("ok", false)) throw new Exception(j.optString("error", "No se pudo cambiar el nombre"));
    } finally {
      c.disconnect();
    }
  }

  /** Datos frescos de UN producto (precio, costo, código y vencimiento del lote más próximo). */
  public static final class Ficha {
    public Integer precio, costo;
    public String barcode, vence;   // vence = DD/MM/AAAA o null
  }

  /** Ficha corta (ficha_etiqueta: 2 consultas); si el servidor es viejo, la completa de antes. */
  public static Ficha ficha(Local l, String sku) throws Exception {
    Ficha f = ficha(l, "ficha_etiqueta", sku);
    return f != null ? f : ficha(l, "ficha_producto", sku);
  }

  private static Ficha ficha(Local l, String accion, String sku) throws Exception {
    HttpURLConnection c = abrir(l.url + "?action=" + accion + "&sku=" + URLEncoder.encode(sku, "UTF-8"), 20000);
    String txt;
    try {
      InputStream in = cuerpo(c);
      ByteArrayOutputStream o = new ByteArrayOutputStream();
      byte[] b = new byte[8192];
      int n;
      // La ficha corta pesa ~1 KB. Si llega mucho más es un servidor viejo que, ante una acción que no conoce, devuelve el
      // catálogo completo: se corta ahí (sin bajarlo) y la app pide la ficha de siempre.
      int tope = "ficha_etiqueta".equals(accion) ? 100000 : Integer.MAX_VALUE;
      while ((n = in.read(b)) > 0) {
        o.write(b, 0, n);
        if (o.size() > tope) return null;
      }
      in.close();
      txt = o.toString("UTF-8");
    } finally {
      c.disconnect();
    }
    JSONObject j = new JSONObject(txt);
    if (!j.optBoolean("ok", false)) return null;
    JSONObject f = j.optJSONObject("ficha");
    if (f == null) return null;
    Ficha out = new Ficha();
    JSONObject p = f.optJSONObject("producto");
    if (p != null) {
      if (p.has("precio") && !p.isNull("precio")) out.precio = (int) Math.round(p.optDouble("precio", 0));
      out.barcode = p.isNull("barcode") ? "" : p.optString("barcode", "");
      for (String k : new String[]{"coste", "costo"})
        if (out.costo == null && p.has(k) && !p.isNull(k)) out.costo = (int) Math.round(p.optDouble(k, 0));
    }
    JSONArray lotes = f.optJSONArray("lotes");
    if (lotes != null && lotes.length() > 0) out.vence = fechaDDMMAAAA(lotes.optJSONObject(0).optString("fechaVencimiento", ""));
    return out;
  }

  /** Acepta DD/MM/AAAA, D/M/AAAA o AAAA-MM-DD. Devuelve DD/MM/AAAA o null. */
  static String fechaDDMMAAAA(String s) {
    s = s == null ? "" : s.trim();
    java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{1,2})/(\\d{1,2})/(\\d{2,4})$").matcher(s);
    if (m.find()) {
      String a = m.group(3);
      if (a.length() == 2) a = "20" + a;
      return String.format(java.util.Locale.ROOT, "%02d/%02d/%s", Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), a);
    }
    m = java.util.regex.Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})").matcher(s);
    if (m.find()) return m.group(3) + "/" + m.group(2) + "/" + m.group(1);
    return null;
  }
}
