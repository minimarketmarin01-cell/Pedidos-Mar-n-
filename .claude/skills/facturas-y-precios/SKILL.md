---
name: facturas-y-precios
description: Cargar facturas de proveedores (stock y costo) y proponer precios de venta en Marín 376 o Argomedo 455. Usar cuando llega una foto o PDF de factura, o al calcular precios.
---

# Facturas y precios

## Qué tienda
- La factura va a la tienda de la dirección que aparece en ella:
  - Marín 376 (Inversiones Salazar Requejo SpA, RUT 77.493.967-9): esquema `marin376`, API `marin-api`.
  - Argomedo 455 / Los Cumpas (Minimarket AZH Limitada, RUT 77.091.283-0): esquema `argomedo455`, API `argomedo-api`.

## Moneda
- Siempre pesos chilenos (CLP), sin decimales. En las facturas el punto separa miles: $22.390 = veintidós mil trescientos noventa. No convertir a otra moneda.

## Carga
1. Extraer producto, cantidad y costo unitario. El costo siempre se carga con IVA incluido.
2. Cargar solo stock y costo: `lote_nuevo` con `precio: null`, `responsable: 'Claude'` y el proveedor.
3. Buscar el producto por el código de barras de la factura, nunca solo por el nombre (ej.: los Guallarauco tienen varios SKU parecidos). Si la factura no trae código, preguntar qué producto llegó.
4. Producto nuevo: crearlo con precio, nunca dejarlo en $0.
5. Verificar en la base que el stock y el costo quedaron cargados.

## Costos que se suman
- Despacho o flete de la factura: repartirlo entre los productos, en proporción a su valor.
- Cheesecakes de Guaio (vienen de 12 porciones): sumar $100 de envase por porción. Las donas (bolsa simple) y el tres leches no llevan ese recargo.

## Precio (preguntar SIEMPRE antes de cambiar un precio de venta)
- Margen sobre venta: Precio = Costo / (1 − Margen). Mínimo 30%.
- Techo: la competencia de al lado vende a costo × 1,3 o 1,4. En productos que el cliente compara, no pasar de ese rango.
- Terminaciones en .90 o .50.
- Mostrar una tabla: Producto | Costo | Precio actual | Margen actual | Precio propuesto | Margen nuevo. Esperar el OK.
- Si hay una promoción vigente (ej.: bebidas 2L a $1.500 en fiestas), no tocar ese precio.

## Pago
- Anotar si la factura es contra entrega o a crédito, y su vencimiento.
