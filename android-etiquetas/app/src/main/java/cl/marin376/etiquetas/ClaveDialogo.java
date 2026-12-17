package cl.marin376.etiquetas;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;

/** Guarda la clave de acceso de la tienda en este equipo y la pide con un cuadro cuando falta. */
public final class ClaveDialogo {
  private static final String PREFS = "etiquetas", K = "clave_acceso";
  private static boolean pidiendo = false;

  public static void cargar(Context c) {
    final Context app = c.getApplicationContext();
    Clave.poner(app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K, ""));
    Clave.alRechazar = () -> app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(K).apply();
  }

  /** Pide la clave si no hay una guardada. listo corre después de guardarla. */
  public static void pedirSiFalta(final Activity a, final Runnable listo) {
    if (!Clave.falta() || pidiendo || a.isFinishing()) return;
    pidiendo = true;
    final EditText campo = new EditText(a);
    campo.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    campo.setHint("Clave de la tienda");
    campo.setSingleLine(true);
    FrameLayout marco = new FrameLayout(a);
    int m = (int) (20 * a.getResources().getDisplayMetrics().density);
    marco.setPadding(m, m / 2, m, 0);
    marco.addView(campo, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    new AlertDialog.Builder(a)
        .setTitle("Clave de acceso")
        .setMessage("Escribe la clave de la tienda. Se pide una sola vez en este equipo.")
        .setView(marco)
        .setCancelable(false)
        .setPositiveButton("Guardar", (d, w) -> {
          pidiendo = false;
          String v = campo.getText().toString().trim();
          if (v.isEmpty()) return;
          a.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(K, v).apply();
          Clave.poner(v);
          if (listo != null) listo.run();
        })
        .setNegativeButton("Ahora no", (d, w) -> pidiendo = false)
        .show();
  }
}
