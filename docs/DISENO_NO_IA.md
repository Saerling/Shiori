# Silencio — cómo dejar de "verse hecho por IA" (investigación, nov 2026)

Fuentes leídas: world.hey.com/kostac (Spot the slop), uxdesign.cc (How to de-slopify), github.com/Laith0003/ux-skill (Anti-AI-slop ban list),
mattqdev.github.io (dark mode), chrisbanes.github.io/haze (materiales), kyant.gitbook.io/backdrop (liquid glass).

Prioridades para el próximo paso de diseño:
1. Un solo vidrio por pantalla: barra flotante y controles del lector. Lo demás, sólido.
2. Capas por luminancia: #1E1E1E → #252525 → #2C2C2C → #333333. Sin sombras genéricas ni glow.
3. Texto en 3 alfas (0.87 / 0.60 / 0.38); separadores blancos al 0.12, 1 dp (o sin separador).
4. Radios según el papel (píldora 50 %, portada 8–12, campo 6, hoja 20–24) y concéntricos (interno = externo − padding).
5. Jerarquía por peso: 32/700 título, 20/600 sección, 15/500 subtítulo, 14–15/400 cuerpo, 11–12/500 etiqueta.
6. Ritmo 4/8 variable; el elemento principal más grande, lo secundario recede.
7. Un acento con significado (acción, progreso, no leído). Nada de texto degradado.
8. Efectos (brillo, haz, destello) UNA vez, nunca en bucle — ya aplicado.
9. Muelles: mover (0.9, 700), color/alfa (1.0, 1600), rebote solo en la píldora elegida (0.6, 800); pulsar = escala 0.96.
10. Ficha: un único botón principal en píldora; descripción a 3 líneas con «más»; géneros en píldoras sin borde.
11. Capítulos: filas de 56–64 dp sin tarjetas; leídos al 0.38.
12. Filtros de fuente: géneros como fichas incluir/excluir — ya aplicado.

## Segunda ronda (Threads, X y el linter ai-design-check)
- En Threads, un diseñador (uxfilkov) revisando otra app de manga: lo primero que arreglaría es la barra inferior
  (demasiados destinos, etiquetas apretadas, contenido detrás que la ensucia: más desenfoque/oscurecido).
- ai-design-check (github.com/enmerasoftware/ai-design-check, 141 reglas, lee Jetpack Compose). Aplicado ya:
  sin etiquetas en mayúsculas espaciadas, metadatos en la misma letra con cifras tabulares (no monoespaciada),
  sin muelles con rebote en la interfaz (amortiguación 0,86), nada en bucle infinito.
- Pendiente de esa lista: listas de tres o más cosas unidas con «·», un radio por nivel de superficie,
  una sola acción principal por pantalla, nada de brillo radial detrás del contenido.

## Tercera ronda (X, Bluesky, Instagram, Facebook — nov 2026)
- X (resumen de un curso «de-slopify»): nada de emoji como iconos; sin franjas de color en el borde de tarjetas;
  espaciado generoso e iconos pequeños; los elementos repetidos con UN estilo compartido; nada de textos de relleno;
  mostrar en vez de explicar; no todo en una pantalla: agrupar y jerarquizar; seguir las convenciones de la categoría.
- Bluesky: herramientas que la gente usa para esto — Impeccable (github.com/pbakaus/impeccable: critique, audit,
  polish), Hallmark (github.com/nutlope/hallmark), unslop (github.com/avivgerz-hue/unslop, 72 reglas + contraste APCA).
  «La UI de IA no falla por un error grande: son mil cortes (márgenes desalineados, paletas genéricas, texto por defecto)».
- Instagram y Facebook: casi todo son vitrinas de pantallas sin consejos; nada nuevo aprovechable.
- Referencia de lector bien hecho en X: Aidoku (iOS).
