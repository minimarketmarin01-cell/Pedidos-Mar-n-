# Pedidos Marín 376

App web (PWA) del minimarket Marín 376: Pedidos, Recepción, Vencimientos, Mermas, etc. Todo vive en `index.html` (más `fiados.html`).

## Publicación y servidor
- GitHub Pages publica sola al fusionar en main. Subir `APP_VERSION` en cada cambio de la app.
- Servidor: código en el repo `marin376-cloudflare`, corre como Supabase Edge Function `marin-api` (esquema `marin376`). `SYNC_URL` apunta directo a la Edge Function (un ajuste global de fetch agrega `?forceFunctionRegion=sa-east-1`; sin eso la función corre en EE. UU. y el catálogo tarda 5-10 s). El Worker `marin376-api` de Cloudflare solo reenvía para accesos antiguos (apps Android viejas). Vuelta de emergencia: `?bd=cloudflare`.
- La base D1 de Cloudflare quedó congelada: no usarla ni usar wrangler.
- Los cambios de Recepción, Vencimientos y Pedidos suelen aplicarse igual en Los Cumpas (repo `Argomedo455`).

## Cómo probar
- Sintaxis: extraer cada `<script>` de `index.html` y compilarlo con `new Function`.
- Navegador: Playwright (ya instalado) abriendo `file://.../index.html` y respondiendo las llamadas a `*workers.dev*` y `*supabase.co*` con `page.route` (respuestas simuladas). Indicar siempre que fue con respuestas simuladas.
## Reglas de trabajo
- Responder en español y corto. El dueño trabaja solo desde el celular.
- Todo cambio va en la rama de trabajo → PR → fusión squash a main.
- Antes de abrir cada PR: `git fetch origin main` y fusionar o rebasar `origin/main` en la rama de trabajo; revisar con `git diff origin/main --stat` que solo salgan los archivos propios. Nunca fusionar un PR desde una rama desactualizada: puede borrar cambios recientes de otras sesiones (pasó el 30-nov en Pedidos-Mar-n-).
- Proponer el flujo antes de una función grande. Preguntar antes de cambiar precios de venta.
- Nunca pedir ni escribir claves o tokens en el chat ni en el código; los secretos viven en el Vault de Supabase o en los ajustes del entorno.
- No poner nombres de modelos de IA en commits, PR ni código.
- Mantener todo en planes gratuitos; avisar si algo se acerca a un límite (Supabase Free: 2 s de CPU por petición, 500k invocaciones/mes, 5 GB de salida/mes).

## Director y ejecutores
- El modelo principal es el **director**: entiende el pedido, planifica, decide y revisa.
- Delega solo tareas grandes e independientes:
  - `ejecutor` (Sonnet): edita, prueba y deja el cambio listo.
  - `buscador` (Haiku): encuentra código o datos, solo lectura.
- Cada encargo lleva: qué hacer, en qué archivos, cómo comprobar que quedó bien y el contexto necesario (el agente no ve la conversación).
- Tareas independientes en paralelo; las dependientes, una tras otra.
- Cambios chicos los hace el director directamente.
- El director nunca da por bueno un resultado sin revisarlo, y es quien hace el PR y la fusión.
