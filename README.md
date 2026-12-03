<p align="center"><img src="docs/img/banner.png" alt="CalandriApp: mesh, LoRa, offline" width="100%"/></p>

**Una app Android chica y propia para usar nodos Meshtastic en el campo: mensajes, mapa offline y
seguimiento de un grupo cerrado, sin cuentas, sin nube y sin internet.**

Versión **2.4.11** | Android 8 o más nuevo | *powered by Meshtastic®*

[![Descargar APK](https://img.shields.io/github/v/release/proto-hommer/calandriapp?label=descargar%20APK&color=2ea44f)](https://github.com/proto-hommer/calandriapp/releases/latest)

**Bajás el APK, lo instalás, emparejás tu nodo por Bluetooth y tenés a tu grupo en el mapa.**

**¿Nuevo en esto?** Empezá por [Si recién llegás](#si-recien-llegas): qué es LoRa, qué es una red mesh, qué es Meshtastic, qué te hace falta y por qué cada proyecto tiene su versión.

<p align="center">
  <img src="docs/img/intro-nodos.png" alt="Intro: se escanea el relieve y aparecen los nodos" width="23%"/>
  &nbsp;
  <img src="docs/img/intro-calandria.png" alt="Intro: los nodos forman la calandria" width="23%"/>
  &nbsp;
  <img src="docs/img/ajustes.png" alt="Ajustes del nodo conectado" width="23%"/>
  &nbsp;
  <img src="docs/img/acerca.png" alt="Acerca de y licencias" width="23%"/>
</p>
<p align="center"><i>La intro (se escanea el relieve, los nodos aparecen en el mapa y se juntan formando la calandria), los ajustes del nodo y el "acerca de".</i></p>

* * *

<a id="si-recien-llegas"></a>
<p><img src="docs/img/titulos/si-recien-llegas.png" alt="Si recién llegás" width="100%"/></p>

Si nunca oíste hablar de LoRa ni de Meshtastic, empezá por acá: en cinco minutos sabés qué es todo
esto, para qué sirve y qué te hace falta.

<p><img src="docs/img/titulos/s-la-idea.png" alt="La idea" height="26"/></p>

Unos aparatos de radio chiquitos, del tamaño de una caja de fósforos, llamados **nodos**, que se pasan
mensajes de texto y posiciones entre ellos **sin internet, sin señal de celular y sin pagar abono**.
Cada uno maneja el suyo desde el celular, por Bluetooth, con una app como esta. Sirve para salidas al
campo o a la montaña, para coordinar un grupo donde no hay señal, o para cuando se corta todo.

<p><img src="docs/img/titulos/s-que-es-lora.png" alt="Qué es LoRa" height="26"/></p>

**LoRa** (de *Long Range*, "largo alcance") es una forma de transmitir por radio pensada para mandar
**pocos datos muy lejos, gastando muy poca batería**. Pensalo como un walkie-talkie que, en vez de voz,
manda mensajes de texto:

- **Llega lejos:** de 1 a 5 km en la ciudad, de 10 a 20 km con vista despejada, y más de 100 km entre
  cerros altos. Lo que más importa es la altura de la antena y lo que haya en el medio (cerros, casas,
  monte).
- **Gasta poco:** un nodo dura días con una batería chica.
- **Es lento:** pasa un mensaje corto (unos 200 caracteres) o una posición; no fotos, audios ni llamadas.
- **Es libre:** usa una banda de radio que no necesita licencia ni abono. En Argentina es la de
  915 a 928 MHz, que Meshtastic llama región **ANZ**.

<p><img src="docs/img/titulos/s-que-es-una-red-mesh.png" alt="Qué es una red mesh" height="26"/></p>

*Mesh* quiere decir malla. En una red mesh no hay una antena central ni una empresa en el medio:
**cada nodo repite lo que oye**, y así un mensaje va saltando de uno a otro hasta llegar.

```
 Vos ───► nodo en un cerro ───► nodo de un vecino ───► tu amigo
              1.er salto              2.º salto
```

- Cada repetición es un **salto**. Un mensaje da como mucho 3 saltos (se puede subir hasta 7), para
  que no ande dando vueltas para siempre.
- Cuantos más nodos haya en la zona, más lejos llega todo y más huecos se cubren. Un nodo fijo en un
  techo o en un cerro (un **repetidor**) ayuda a todos los que lo oyen.
- No hay un punto único que, si se cae, corta todo: si un nodo se apaga, los demás siguen repitiendo.

<p><img src="docs/img/titulos/s-que-es-meshtastic.png" alt="Qué es Meshtastic" height="26"/></p>

[Meshtastic](https://meshtastic.org) es un proyecto libre y gratuito que convierte placas LoRa baratas
en nodos de una red mesh. Tiene tres partes:

- **El firmware**, el programa que corre adentro del nodo. Se instala una vez (eso es **flashear**) y
  después se actualiza de vez en cuando.
- **La red**: todos los nodos Meshtastic se entienden entre sí, sean de quien sean. En muchas ciudades
  ya hay nodos de otra gente que te repiten los mensajes sin que tengas que hacer nada.
- **Las apps**, que hablan con el nodo: la oficial (Android, iPhone y web) y otras independientes, como
  esta.

Los mensajes viajan **cifrados**. Hay un **canal público** (se llama LongFast) que cualquiera puede
leer, y se pueden crear **canales privados** con una clave que solo tienen los del grupo. CalandriApp
arma ese canal privado por vos y lo comparte con un QR.

<p><img src="docs/img/titulos/s-que-te-hace-falta.png" alt="Qué te hace falta" height="26"/></p>

1. **Un nodo** con Bluetooth. Se consiguen armados (Heltec, LilyGO, RAK, Seeed y muchos más) o se arman,
   como el [Calandria MK1](https://github.com/proto-hommer/calandria-mk1-epaper). En América tiene que
   ser de la banda de **915 MHz** (no de 433 ni de 868).
2. **El firmware de Meshtastic** en el nodo. Muchos ya vienen con él; si no, se instala desde el
   navegador con el [flasher oficial](https://flasher.meshtastic.org). Para el MK1 está el
   [Calandria Flasher](https://proto-hommer.github.io/calandria-flasher/).
3. **La antena siempre puesta** mientras el nodo esté prendido: transmitir sin antena puede quemar la
   radio.
4. **Un celular Android** con esta app (ver [Descargar e instalar](#descargar-e-instalar)).
5. Para hablar con otros, que **ellos también tengan un nodo**. Se suman a tu grupo escaneando un QR.

<p><img src="docs/img/titulos/s-palabras-que-vas-a-ver.png" alt="Palabras que vas a ver" height="26"/></p>

| Palabra | Qué quiere decir |
|---|---|
| **Nodo** | Cada aparato de radio de la red. El tuyo es el que está conectado al celular. |
| **Salto** | Cada vez que otro nodo repite tu mensaje. "Directo" = te oyó sin intermediarios. |
| **Canal** | Una "sala" de chat con su clave. Tu grupo es un canal privado. |
| **Repetidor** o **router** | Un nodo fijo, puesto en alto, que está para repetir lo de los demás. |
| **Rol** | Cómo se porta un nodo: de mano (cliente), repetidor (router), base… |
| **RSSI** | Qué tan fuerte llegó la señal, en dBm: −60 es muy fuerte, −120 está al límite. |
| **SNR** | Qué tan limpia llegó, en dB: positivo es bueno; por debajo de −15 está al límite. |
| **Margen** | Cuánto le sobra a un enlace, en dB. Con 10 dB o más es estable. |
| **Firmware** / **flashear** | El programa del nodo / instalárselo. |
| **APK** | El instalador de una app de Android, para instalarla sin Play Store. |
| **Waypoint** | Un punto marcado en el mapa (campamento, peligro…) que ve todo el grupo. |

<p><img src="docs/img/titulos/s-la-familia-calandria-y-sus-versiones.png" alt="La familia Calandria y sus versiones" height="26"/></p>

Calandria son varios proyectos que se usan juntos, pero cada uno anda solo y va a su ritmo:

| Proyecto | Qué es | Última versión |
|---|---|---|
| **CalandriApp** (este repo) | La app Android. Anda con **cualquier** nodo Meshtastic con Bluetooth. | [![app](https://img.shields.io/github/v/release/proto-hommer/calandriapp?label=&color=2ea44f)](https://github.com/proto-hommer/calandriapp/releases/latest) |
| [**Calandria MK1 epaper**](https://github.com/proto-hommer/calandria-mk1-epaper) | Un nodo de bolsillo con pantalla e-paper, hecho a mano, y su firmware. | [![mk1](https://img.shields.io/github/v/release/proto-hommer/calandria-mk1-epaper?label=&color=ff7a2f)](https://github.com/proto-hommer/calandria-mk1-epaper/releases/latest) |
| [**Calandria Base**](https://github.com/proto-hommer/calandria-base) | El cliente web para un nodo fijo conectado a una PC: chat, mapa, grupo y un bot de IA local. | 0.1 alpha |
| [**Calandria Flasher**](https://github.com/proto-hommer/calandria-flasher) | Una página web para instalarle el firmware al MK1 por USB, desde Chrome o Edge. | [abrir](https://proto-hommer.github.io/calandria-flasher/) |
| [**calandria-datos**](https://github.com/proto-hommer/calandria-datos) | Los datos de monte y ciudad que usa la app para calcular el alcance. | — |

**Por qué tienen números distintos.** La app y el MK1 no dependen uno del otro (la app anda con
cualquier nodo y el MK1 anda con cualquier app), así que cada uno lleva su propio número. Los dos se
numeran igual, **X.Y.Z**:

- **Z**, el último, sube con los **arreglos** (la 2.3.1 corrigió algo de la 2.3.0);
- **Y**, el del medio, con **funciones nuevas** (la 2.3.0 sumó el monte y la ciudad);
- **X**, el primero, con un **cambio grande** (la 2.0 cambió toda la interfaz).

El MK1 va por la **0.x** porque todavía es **alpha**, un prototipo en desarrollo: llega a 1.0 cuando
tenga GPS, batería y carcasa. Su firmware es Meshtastic **2.8.3** con los cambios del Calandria encima;
por eso a la app oficial le dice "2.8.3", y CalandriApp, que además lee la versión del Calandria, te
avisa si está al día. La app se actualiza sola desde Ajustes; el MK1, con el Calandria Flasher.

* * *

<p><img src="docs/img/titulos/que-es-esto.png" alt="Qué es esto" width="100%"/></p>

CalandriApp habla con un nodo [Meshtastic](https://meshtastic.org) por Bluetooth y usa la API pública
de Meshtastic. **No es un fork de la app oficial**: es una app más simple, hecha para un uso concreto,
trabajo de campo con un grupo cerrado:

Las capturas usan un **grupo de ejemplo inventado** (una expedición en el valle de Calamuchita): ni los
nodos ni las posiciones son de nadie real.

<p><img src="docs/img/titulos/s-el-mapa-y-los-nodos.png" alt="El mapa y los nodos" height="26"/></p>

<p align="center">
  <img src="docs/img/mapa-noche.png" alt="Mapa con el grupo, los repetidores, rastros y waypoints" width="32%"/>
  &nbsp;
  <img src="docs/img/mapa-detalle.png" alt="Detalle de los íconos de los nodos" width="62%"/>
</p>

**Mapa offline** con los nodos del grupo, su rastro (la línea que dejan al moverse) y los waypoints.
Cada nodo se lee de un vistazo por su **color**, su **forma** y su **borde**:

| Cómo se ve | Qué es | En el ejemplo |
|---|---|---|
| **Círculo** de color, con barras al lado | Del grupo: cada persona tiene su color, el mismo en el mapa y en el chat. Tres barras: directo o 1 salto; dos: 2-3 saltos; una: 4-5 | ANA, JUAN, SOFI |
| **Anillo cortado naranja** | Del grupo, perdido: no se lo oye hace rato (la etiqueta dice hace cuánto) | TOMI |
| **Rombo** de color | Fijo del grupo: router | |
| **Hexágono** de color | Fijo del grupo en rol **Base**: repite como router lo de sus favoritos | BASE |
| **Rombo gris chico** | Ajeno (no es del grupo): solo sirve de repetidor; nombre **violeta** si repite | SRC2, CHMP |
| Retícula **cian** | Vos: el teléfono y el nodo conectado. El cian es solo tuyo | VOS |
| Emoji con un palito | Waypoint (campamento, peligro, auto…) | ⛺ ⚠️ 🚗 |

Los ajenos que no se oyen hace más de 30 minutos se ocultan del mapa hasta que vuelven a oírse (los routers, a las 13 horas: el firmware los hace transmitir cada 12). La
leyenda de abajo a la izquierda se puede achicar.

<p><img src="docs/img/titulos/s-la-ficha-de-un-nodo.png" alt="La ficha de un nodo" height="26"/></p>

<p align="center">
  <img src="docs/img/ficha-nodo.png" alt="Ficha de un nodo del grupo" width="32%"/>
  &nbsp;
  <img src="docs/img/nodos.png" alt="Lista de nodos" width="32%"/>
  &nbsp;
  <img src="docs/img/waypoint.png" alt="Ficha de un waypoint" width="32%"/>
</p>

Tocás un nodo y aparece su ficha: hace cuánto se lo oyó, el enlace (saltos o SNR), la batería, a qué
distancia y en qué dirección está, su rastro y el modelo de placa. Desde ahí le escribís, vas hacia él
(**IR**), ves el perfil del terreno, cargás los datos de su antena lo marcás como **favorito** (☆ Fav) en tu nodo, o lo **ocultás un minuto** ("Ocultar 1 min") si te tapa lo que querés mostrar en el mapa. En **Más → Trazar ruta** ves por qué repetidores pasa la ida y la vuelta hasta ese nodo y con qué señal (SNR) se oyó cada salto, en verde (bueno), amarillo (justo) o rojo (flojo); el camino se dibuja en el mapa: la ida en azul y la vuelta punteada en rosa. Los favoritos importan en el rol **Base**: el nodo les da prioridad a sus mensajes. En la pestaña **Nodos** está la
misma información en lista: primero los del grupo y después los repetidores y otros. Mantené apretado
un nodo de la lista para verlo en el mapa. Los waypoints tienen su propia ficha (quién lo puso, si vence,
a qué distancia está) y también se puede ir hacia ellos; se crean con un toque largo en el mapa.

<p><img src="docs/img/titulos/s-ir-a-un-nodo-o-waypoint.png" alt="Ir a un nodo o waypoint" height="26"/></p>

<p align="center">
  <img src="docs/img/ir-a.png" alt="Ruta a pie hasta un nodo, por senderos" width="32%"/>
  &nbsp;
  <img src="docs/img/navegacion.png" alt="Navegación guiada: próximo giro arriba, lo que falta abajo" width="32%"/>
  &nbsp;
  <img src="docs/img/rutas-ajustes.png" alt="Ajustes: mapas y rutas sin conexión" width="32%"/>
</p>

Sin salir de la app: tocás **IR** en la ficha de un nodo o de un waypoint y la app te marca el camino
**por calles y senderos**, a pie, en bici o en auto, con lo que falta, el tiempo estimado, el rumbo y
cuánto sube. Si te salís del camino recalcula, y si el destino es un nodo que se mueve, lo sigue. Al
llegar te avisa.

Con **INICIAR NAVEGACIÓN** te guía como un navegador de auto: el mapa te sigue de cerca, girado hacia
donde vas, con una flecha en tu posición; arriba, el próximo giro ("en 150 m, girá a la derecha", la
salida de la rotonda) y abajo, lo que falta y la hora de llegada. La pantalla queda prendida.

Funciona **sin señal**: las rutas se calculan en el teléfono con [BRouter](https://github.com/abrensch/brouter).
Los datos de cada zona se bajan una sola vez (Córdoba y alrededores son unos 11 MB) desde el mismo panel
o desde Ajustes → App → Rutas sin conexión. Sin esos datos, muestra la línea recta con la distancia y el
rumbo. **GUARDAR EL CAMINO** baja además el relieve (y el mapa, si la fuente lo permite) de los
cuadrantes por donde pasa la ruta.

<p><img src="docs/img/titulos/s-alcance-y-perfil-del-terreno.png" alt="Alcance y perfil del terreno" height="26"/></p>

<p align="center">
  <img src="docs/img/alcance.png" alt="Cobertura de un nodo fijo según el relieve, con la escala CMRmap" width="32%"/>
  &nbsp;
  <img src="docs/img/perfil-pasa.png" alt="Perfil del terreno: el enlace pasa" width="32%"/>
  &nbsp;
  <img src="docs/img/perfil-no-pasa.png" alt="Perfil del terreno: el enlace no pasa" width="32%"/>
</p>

- **Cobertura según el relieve**: con un toque largo sobre un nodo al que le cargaste los datos de la
  antena, se pinta la señal que le llegaría a alguien de mano en 25 km a la redonda, de violeta (al
  límite) a amarillo (fuerte), con la escala CMRmap. Lo que queda sin pintar es sombra detrás de los
  cerros o demasiado lejos. Se calcula en el teléfono, sin internet si ya está el relieve de la zona.
  Es una estimación (un solo filo por camino); para un enlace puntual está el perfil. La altura de la antena puede salir sola del GPS del nodo (su altitud menos el terreno).
- **Antenas compartidas con el grupo**: cargá la antena de **tu** nodo (en su ficha, o con "Cargar mi
  antena" en el perfil) y la app se la pasa al grupo por el canal privado. Los demás con CalandriApp o
  Calandria Base la usan sola para el perfil y el alcance, sin cargar nada ("la cargó su dueño"). Lo que
  cargues a mano para otro nodo le gana a lo que llega por radio.
- **Perfil del terreno** entre vos y cualquier nodo: el corte del relieve, la línea de vista, la zona de
  Fresnel (las líneas punteadas) y si el enlace **pasa, está al límite o no pasa**, con el margen en
  dB. En el ejemplo, la base pasa con +17 dB aunque un cerro roza la línea de vista; JUAN, del otro lado
  de las sierras, no pasa. Usa el relieve del SRTM (≈30 m), que se baja por zonas y queda guardado.
- **Monte y ciudad**: la cobertura y el perfil tienen en cuenta qué hay sobre el suelo (ESA WorldCover
  y la altura de copas de ETH). Una antena metida entre árboles o casas pierde señal, y el monte en el
  camino suma altura a los cerros (en el perfil, la franja verde). Por ahora, provincia de Córdoba; en
  otras zonas se calcula solo con el relieve.
- **Mediciones reales**: cada paquete que llega directo se guarda con las dos posiciones y la señal
  (solo en el teléfono). El botón **MED** del mapa muestra dónde hubo señal de verdad, y en Ajustes →
  App se comparan con el modelo (cuánto le erra) o se exportan a CSV.

<p><img src="docs/img/titulos/s-mensajes.png" alt="Mensajes" height="26"/></p>

<p align="center">
  <img src="docs/img/chat.png" alt="Chat del grupo con respuestas y saltos" width="32%"/>
</p>

Al grupo, al canal público y directos, con confirmación de entrega y reintento. Cada mensaje dice
cuántos **saltos** dio ("directo", "2 saltos"…). Mantené apretado un mensaje para **responderlo**: la
respuesta lleva la cita arriba. Llegan **avisos** dentro de la app y notificaciones con la app cerrada
o la pantalla apagada: la conexión sigue en segundo plano y se reconecta sola si se corta.

<p><img src="docs/img/titulos/s-grupo-cerrado.png" alt="Grupo cerrado" height="26"/></p>

<p align="center">
  <img src="docs/img/grupo.png" alt="Pestaña Grupo con el QR para sumar a otros" width="32%"/>
</p>

En dos toques crea un canal privado con clave AES-256 y lo comparte por **QR**, en el formato estándar
de Meshtastic (sirve también con la app oficial). El nombre del grupo se puede cambiar después: los
demás vuelven a escanear el QR. El QR de la captura es del grupo inventado.

**Varios grupos a la vez** (desde la 2.4): el mismo nodo puede estar, por ejemplo, en el grupo de la
familia y en el del trabajo. Al escanear el QR de otro grupo, la app ofrece **sumarlo** (seguís en los que
tenés) o reemplazar todo. Cada grupo tiene su QR, su chat y sus miembros; al crear un waypoint se elige
para qué grupo es. Dos cosas de Meshtastic: todos los grupos de un nodo usan la misma radio (región, modo
y slot), y el nodo manda su posición solo por un canal. En **Ajustes → Nodo → Posición → Ubicación por
grupo** elegís para cada grupo **exacta**, **aproximada** (una zona de ≈ 90 m a ≈ 6 km) o **apagada**
(en un canal público, como mucho ≈ 1,5 km). El primero con ubicación la recibe del nodo, siempre; a los
otros se la manda la app mientras está conectada, y el nodo la redondea según lo que elegiste para cada uno.

<p><img src="docs/img/titulos/s-mapas-sin-conexion.png" alt="Mapas sin conexión" height="26"/></p>

<p align="center">
  <img src="docs/img/cuadricula.png" alt="Cuadrícula de mapas sin conexión" width="32%"/>
</p>

En Ajustes → App → Mapas sin conexión hay una cuadrícula sobre el mapa (1-A, 2-B…): **verde** lo bajado,
**amarillo** lo que se está bajando, **naranja** lo que está a medias y **rojo** lo que falta. Tocás
los cuadrantes que querés (quedan con borde cian) y se baja todo junto: el relieve y, si la fuente lo
permite, el mapa.

<p><img src="docs/img/titulos/s-modo-dia.png" alt="Modo día" height="26"/></p>

<p align="center">
  <img src="docs/img/modo-dia.png" alt="Modo día: mapa" width="32%"/>
  &nbsp;
  <img src="docs/img/modo-dia-nodos.png" alt="Modo día: lista de nodos" width="32%"/>
</p>

En Ajustes → App → Apariencia: **Noche** (oscura y sin brillos), **Día** (clara, para leer al sol) o
**Auto** (según el tema del teléfono). Desde la 2.0 las dos usan la misma lógica: cada color tiene un solo
trabajo (blanco para leer y tocar, cian para vos, naranja para lo que pide atención) y la forma dice qué
es cada nodo.

<p><img src="docs/img/titulos/s-y-ademas.png" alt="Y además" height="26"/></p>

- **Posición del celular** al grupo a través del nodo, para nodos sin GPS.
- **Ajustes del nodo conectado**, en pestañas: Nodo (nombre, rol, posición, reinicio), LoRa (radio y canales), App y Acerca de. Avisa si algo
  quedó mal configurado (por ejemplo, la radio en modo manual, que deja de ver a los nodos ajenos).
- **Nodos Calandria**: reconoce los [Calandria MK1 epaper](https://github.com/proto-hommer/calandria-mk1-epaper)
  y muestra su firmware y si está al día con la última versión publicada.
- **Mensajes rápidos** del nodo ("OK", "Voy", "Llegué"…): se editan desde la app y se mandan desde la
  pantalla del nodo con el encoder, sin teclado.
- **Se actualiza sola** desde los releases de este repo, verificando la firma.

La calandria es un pájaro cantor de acá. En el logo está dibujada como una malla de nodos
conectados, y el ojo es el nodo principal.

* * *

<p><img src="docs/img/titulos/por-que-se-hizo.png" alt="Por qué se hizo" width="100%"/></p>

Arrancó con el [Calandria MK1 epaper](https://github.com/proto-hommer/calandria-mk1-epaper) (antes "Mesh Paper 1.54"), un nodo
Meshtastic de bolsillo con pantalla e-paper. Ese nodo **no tiene GPS**: su posición la tiene que
mandar el celular. Y en el campo, lo que hacía falta era poco y concreto:

- saber **dónde está cada uno del grupo** y si se lo está oyendo bien;
- **mandarse mensajes** sin depender de la señal del celular;
- tener el **mapa sin internet**;
- que los nodos de afuera sirvan **solo de repetidores**, sin mezclarse con el grupo.

La app oficial hace muchísimo más, pero para esto sobraba. CalandriApp hace eso, de forma simple y
sin cuentas, sin nube ni servicios de Google: todo queda en el teléfono.

**Es libre y gratis: la puede bajar y usar el que quiera**, con su propio nodo y su propio grupo.

* * *

<a id="descargar-e-instalar"></a>
<p><img src="docs/img/titulos/descargar-e-instalar.png" alt="Descargar e instalar" width="100%"/></p>

1. Bajá el `CalandriApp-2.4.11.apk` de la [última versión](https://github.com/proto-hommer/calandriapp/releases/latest).
2. Abrilo en el celular. Android va a pedir permiso para **instalar apps de origen desconocido**:
   dáselo al navegador o al gestor de archivos con el que lo abriste.
3. Abrí CalandriApp, dale los permisos de **Bluetooth** y **ubicación**, tocá **BUSCAR** y
   **EMPAREJAR** tu nodo. El PIN por defecto es `123456`, o el que muestre la pantalla del nodo.
4. En **Grupo**, creá un grupo nuevo o escaneá el QR de alguien que ya lo tenga.

La próxima vez se conecta sola al último nodo.

**Si no aparece el nodo:** en Android 8 a 11 hay que tener **prendida la ubicación** del teléfono para
buscar por Bluetooth (la app avisa). Y el nodo no se anuncia mientras está conectado a otra app, como
la oficial de Meshtastic: cerrala o desconectalo de ahí. Si ya lo emparejaste desde los ajustes de
Android, aparece igual en la lista con el botón CONECTAR.

<p><img src="docs/img/titulos/s-con-que-nodos-anda.png" alt="Con qué nodos anda" height="26"/></p>

Con **cualquier nodo Meshtastic que tenga Bluetooth**: Heltec, LilyGO (T-Beam, T-Echo, T-Deck),
RAK, Seeed, ThinkNode, Station G2 y el resto de los 154 modelos que conoce Meshtastic, en
cualquier región. Conviene firmware **2.5 o más nuevo**: la app avisa si el del nodo es más viejo.

Probada en un Motorola moto e22 (Android 12) conectada a un nodo Seeed XIAO ESP32-S3 + Wio-SX1262,
con un Calandria MK1 epaper en el grupo, en la región ANZ (Argentina).

Por ahora **solo por Bluetooth**: los nodos que solo se conectan por WiFi o USB (por ejemplo, con
RP2040 o `meshtasticd` en Linux) todavía no.

* * *

<p><img src="docs/img/titulos/el-grupo-cerrado.png" alt="El grupo cerrado" width="100%"/></p>

La app arma el grupo como lo recomienda la documentación de Meshtastic:

- **Canal principal = privado del grupo**, con clave AES-256 aleatoria. La posición y la telemetría
  salen por ahí, cifradas.
- **Secundario = canal público** (LongFast), para hablar con gente de afuera.
- **Slot de frecuencia fijo** (el 20 en ANZ con LongFast), para que los nodos públicos nos sigan
  oyendo y repitiendo aunque el canal principal tenga otro nombre.
- Se comparte con la **URL / QR estándar de Meshtastic**: cada miembro puede usar esta app o la oficial.

Un nodo cuenta como **del grupo** cuando alguna vez se lo oyó por el canal privado, es decir, cuando
tiene la clave. Los demás se muestran como repetidores.

* * *

<p><img src="docs/img/titulos/como-se-hizo.png" alt="Cómo se hizo" width="100%"/></p>

Por etapas, compilando y probando cada una en un teléfono real antes de pasar a la siguiente:

1. **Bluetooth**: conectar, emparejar con PIN, leer la configuración y listar los nodos.
2. **Grupo**: crear el canal privado con el slot fijado, compartirlo y unirse por QR.
3. **Mensajes** de canal y directos, con confirmación de entrega y reintento.
4. **Posición del celular** al nodo, periódica y por el canal privado.
5. **Mapa offline** con osmdroid: nodos del grupo con su rastro y waypoints.

Después vinieron:

- la interfaz tipo HUD, con el mapa como pantalla principal;
- los colores por saltos y el anillo de señal de los nodos ajenos;
- la pestaña de ajustes del nodo y el estimador de alcance;
- el soporte de todas las regiones y placas;
- la marca, con el ícono adaptativo y la intro animada;
- el aspecto neón, con paneles de vidrio esmerilado sobre el mapa (hasta la 1.9; desde la 2.0, una
  interfaz más sobria, con la señal en barras y un color para cada cosa).

Algunas cosas que salieron en el camino:

- **El canal 0 no siempre es "el grupo".** El nodo deja en canal 0 a los nodos de los que nunca
  recibió el nombre, y los mensajes directos cifrados con clave pública también llegan con canal 0.
  Por eso la app solo cuenta como del grupo a quien se oyó por el canal privado de verdad.
- **El mapa respeta las reglas de OpenStreetMap**: muestra su atribución, respeta la caché de sus
  servidores y no baja zonas enteras de ellos. Para usarlo sin conexión, se importa un `.mbtiles` o
  se pone un servidor de mapas propio.
- **La marca se genera sola**: el ícono en todas las densidades, el monocromo de Android 13, los
  logos y la geometría de la intro salen de un único `marca.svg`, con un script
  (ver [`assets/brand/README.md`](assets/brand/README.md)).

* * *

<p><img src="docs/img/titulos/privacidad.png" alt="Privacidad" width="100%"/></p>

- Sin cuentas, sin nube, sin Google Play Services, sin analíticas.
- Los mensajes, rastros, waypoints y datos de antenas quedan **solo en el teléfono**. La única excepción
  es la antena de tu propio nodo, que se le pasa al grupo **cifrada por el canal privado**.
- La ubicación del celular se usa para el mapa y, si lo dejás prendido, para pasársela al nodo, que
  la manda **cifrada por el canal privado del grupo**. A cada grupo le llega con la precisión que elegiste
  (exacta, aproximada o nada); por el canal público, por defecto, no sale.
- Lo único que sale a internet son los tiles del mapa y del relieve, si tenés "usar internet" prendido,
  los datos de rutas de una zona cuando los pedís (de brouter.de: el servidor solo sabe qué cuadro de
  5° bajaste), y, al abrir la app, una consulta a GitHub para ver si hay una versión nueva (se apaga en
  Ajustes → Acerca de → Actualizaciones). Las actualizaciones se bajan de los releases de este repo y solo se
  instalan si están firmadas con el mismo certificado y coinciden con su SHA-256.

* * *

<p><img src="docs/img/titulos/lo-que-viene.png" alt="Lo que viene" width="100%"/></p>

- Conexión por **WiFi** y por **USB**, para nodos sin Bluetooth.
- Capturas nuevas con la interfaz 2.0 (las de este README todavía son de la 1.x).

* * *

<p><img src="docs/img/titulos/compilar-desde-el-codigo.png" alt="Compilar desde el código" width="100%"/></p>

Hace falta Android Studio, o su JDK, y el submódulo de los protobufs de Meshtastic:

```
git clone --recurse-submodules https://github.com/proto-hommer/calandriapp.git
cd calandriapp
./gradlew assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/`. Para una versión de publicación firmada con tu propia
clave, ver el comentario sobre la firma en `app/build.gradle.kts`.

* * *

<p><img src="docs/img/titulos/creditos-marcas-y-licencias.png" alt="Créditos, marcas y licencias" width="100%"/></p>

- **powered by Meshtastic®.** Meshtastic® es una marca registrada de Meshtastic LLC. Los componentes de
  software de Meshtastic se publican bajo distintas licencias; ver [GitHub](https://github.com/meshtastic)
  para más detalles. CalandriApp es una app independiente: **no es la app oficial ni está patrocinada
  ni respaldada por el proyecto Meshtastic**. Sin garantía: se usa bajo tu propio riesgo.
- Datos del mapa © colaboradores de [OpenStreetMap](https://www.openstreetmap.org/copyright),
  disponibles bajo la licencia ODbL.
- Rutas calculadas en el teléfono con [BRouter](https://github.com/abrensch/brouter) (MIT), con datos
  de OpenStreetMap preparados por brouter.de.
- Relieve: SRTM, cortesía del U.S. Geological Survey, a través de
  [Terrain Tiles](https://registry.opendata.aws/terrain-tiles/) (AWS Open Data, Mapzen / Tilezen).
- Monte y ciudad: © ESA WorldCover project 2021 / Contains modified Copernicus Sentinel data (2021)
  processed by ESA WorldCover consortium, y altura de copas de Lang et al. (2023), *ETH Global
  Sentinel-2 10 m Canopy Height (2020)*. Ambos CC BY 4.0; procesados con `tools/wc_tiles.py` y publicados
  en [calandria-datos](https://github.com/proto-hommer/calandria-datos).
- Usa los [protobufs de Meshtastic](https://github.com/meshtastic/protobufs) (GPL-3.0),
  [osmdroid](https://github.com/osmdroid/osmdroid), [ZXing](https://github.com/zxing/zxing) y
  [zxing-android-embedded](https://github.com/journeyapps/zxing-android-embedded) (Apache-2.0),
  [Haze](https://github.com/chrisbanes/haze) (Apache-2.0),
  Protocol Buffers (BSD-3-Clause), AndroidX / Jetpack Compose y Kotlin (Apache-2.0). El logo usa
  la tipografía Space Grotesk (OFL-1.1).

<p><img src="docs/img/titulos/licencia.png" alt="Licencia" width="100%"/></p>

CalandriApp es software libre bajo la **[GNU GPL v3](LICENSE)**: la podés usar, estudiar, compartir
y modificar, siempre que lo que distribuyas también sea libre y con su código.
