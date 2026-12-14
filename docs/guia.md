# Guía completa de CalandriApp

Todo lo que hace la app, con detalle. Para empezar alcanza con el [README](../README.md).

Las capturas usan un **grupo de ejemplo inventado** (una expedición en el valle de Calamuchita): ni los
nodos ni las posiciones son de nadie real.

- [El mapa y los nodos](#el-mapa-y-los-nodos)
- [La ficha de un nodo](#la-ficha-de-un-nodo)
- [Administrar un nodo a distancia](#administrar-un-nodo-a-distancia)
- [Ir a un nodo o waypoint](#ir-a-un-nodo-o-waypoint)
- [Alcance y perfil del terreno](#alcance-y-perfil-del-terreno)
- [Mensajes](#mensajes)
- [Grupos](#grupos)
- [Mapas sin conexión](#mapas-sin-conexión)
- [Modo día](#modo-día)
- [Y además](#y-además)
- [Con qué nodos anda](#con-qué-nodos-anda)
- [Palabras que vas a ver](#palabras-que-vas-a-ver)
- [Las versiones de la familia Calandria](#las-versiones-de-la-familia-calandria)
- [Cómo se hizo](#cómo-se-hizo)

## El mapa y los nodos

<p align="center">
  <img src="img/mapa-noche.png" alt="Mapa con el grupo, los repetidores, rastros y waypoints" width="32%"/>
  &nbsp;
  <img src="img/mapa-detalle.png" alt="Detalle de los íconos de los nodos" width="62%"/>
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

Los ajenos que no se oyen hace más de 30 minutos se ocultan del mapa hasta que vuelven a oírse (los
routers, a las 13 horas: el firmware los hace transmitir cada 12). La leyenda de abajo a la izquierda se
puede achicar.

## La ficha de un nodo

<p align="center">
  <img src="img/ficha-nodo.png" alt="Ficha de un nodo del grupo" width="32%"/>
  &nbsp;
  <img src="img/nodos.png" alt="Lista de nodos" width="32%"/>
  &nbsp;
  <img src="img/waypoint.png" alt="Ficha de un waypoint" width="32%"/>
</p>

Tocás un nodo y aparece su ficha: hace cuánto se lo oyó, el enlace (saltos o SNR), la batería, a qué
distancia y en qué dirección está, su rastro y el modelo de placa. Desde ahí:

- le escribís, o vas hacia él (**IR**);
- ves el **perfil del terreno** y cargás los datos de su antena;
- lo marcás como **favorito** (☆ Fav) en tu nodo, o lo **ocultás un minuto** si te tapa el mapa;
- en tu propia ficha, **Mandar ubicación** la manda en ese momento a un grupo; en la de otro nodo,
  **Más → Mandarle mi ubicación** se la manda solo a él;
- en **Más → Trazar ruta** ves por qué repetidores pasa la ida y la vuelta y con qué señal se oyó cada
  salto: verde (bueno), amarillo (justo) o rojo (flojo). El camino se dibuja en el mapa: la ida en azul
  y la vuelta punteada en rosa.

Los favoritos importan en el rol **Base**: el nodo les da prioridad a sus mensajes. En la pestaña
**Nodos** está lo mismo en lista: primero los del grupo y después los repetidores y otros. Mantené
apretado un nodo de la lista para verlo en el mapa. Los waypoints tienen su propia ficha (quién lo puso,
si vence, a qué distancia está) y se crean con un toque largo en el mapa.

## Administrar un nodo a distancia

Desde la versión 2.5 podés cambiarle los ajustes a otro nodo del grupo **por radio**: el repetidor del
techo o del cerro, una base, el nodo de alguien de la familia. Usa la administración remota de Meshtastic
(firmware 2.5 o más nuevo): los mensajes van cifrados con las llaves de los dos nodos y solo los acepta si
el que manda está autorizado.

**1. Autorizar (una vez, conectado al nodo que vas a administrar).** En Ajustes → Nodo →
**Administradores** elegís de la lista del grupo quién lo puede administrar y tocás *Autorizar*. Entran
hasta 3. La app copia la llave pública sola; solo aparecen los del grupo que ya mandaron su ficha (pasa
solo cada tanto, o con *Pedir datos* en su ficha). El nodo guarda y se reinicia, y la app se reconecta.
*Quitar* le saca el permiso a alguien.

**2. Administrar.** Conectado a tu nodo autorizado, abrís la ficha del otro → **Más → Administrar**. La
app le pide sus datos (tarda unos segundos por paso, más si está a varios saltos) y muestra:

- nombre largo y corto;
- rol y qué repite;
- saltos y potencia;
- cada cuánto manda la posición, y fijarla donde está ahora o sacarle la fija;
- reiniciarlo.

*Guardar* manda todo junto en una sola tanda y el nodo lo aplica al final (algunos cambios lo reinician).

**Lo que no se cambia a distancia:** región, modo de la radio, slot y canales. Si eso queda mal, el nodo
deja de oír al resto y hay que ir hasta donde está: por eso la app no lo ofrece.

Después de guardar, la app **le vuelve a preguntar al nodo** lo que cambiaste y lo compara: recién ahí
dice "Quedó aplicado: el nodo lo confirmó". Si no coincide, lo avisa.

**Huellas.** Cada nodo tiene una huella corta (por ejemplo `3f1a 9c07 b2e4`) que se ve en Ajustes →
Nodo → Administradores, la tuya y la de cada administrador. Antes de autorizar a alguien, comparala con
la que ve esa persona en su app: así sabés que es quien dice ser. Si un nodo del grupo aparece con otra
llave distinta de la que ya conocías, la app avisa y no deja autorizarlo. Al administrar un nodo que es
repetidor o base, avisa arriba que otros dependen de él.

Si algo falla, la app lo dice en criollo: "ese nodo no te autorizó", "no llega hasta ese nodo (probá
Trazar ruta)", "le falta tu llave"… Si el nodo se reinició en el medio, no pasa nada: cada vez que
guardás, la app abre una sesión nueva.

## Ir a un nodo o waypoint

<p align="center">
  <img src="img/ir-a.png" alt="Ruta a pie hasta un nodo, por senderos" width="32%"/>
  &nbsp;
  <img src="img/navegacion.png" alt="Navegación guiada: próximo giro arriba, lo que falta abajo" width="32%"/>
  &nbsp;
  <img src="img/rutas-ajustes.png" alt="Ajustes: mapas y rutas sin conexión" width="32%"/>
</p>

Tocás **IR** en la ficha de un nodo o de un waypoint y la app te marca el camino **por calles y
senderos**, a pie, en bici o en auto, con lo que falta, el tiempo estimado, el rumbo y cuánto sube. Si
te salís del camino recalcula, y si el destino es un nodo que se mueve, lo sigue. Al llegar te avisa.

Con **INICIAR NAVEGACIÓN** te guía como un navegador de auto: el mapa te sigue girado hacia donde vas;
arriba, el próximo giro ("en 150 m, girá a la derecha") y abajo, lo que falta y la hora de llegada.

Funciona **sin señal**: las rutas se calculan en el teléfono con [BRouter](https://github.com/abrensch/brouter).
Los datos de cada zona se bajan una sola vez (Córdoba y alrededores son unos 11 MB) desde Ajustes → App
→ Rutas sin conexión. Sin esos datos, muestra la línea recta con la distancia y el rumbo.
**GUARDAR EL CAMINO** baja además el relieve y el mapa de los cuadrantes por donde pasa la ruta.

## Alcance y perfil del terreno

<p align="center">
  <img src="img/alcance.png" alt="Cobertura de un nodo fijo según el relieve, con la escala CMRmap" width="32%"/>
  &nbsp;
  <img src="img/perfil-pasa.png" alt="Perfil del terreno: el enlace pasa" width="32%"/>
  &nbsp;
  <img src="img/perfil-no-pasa.png" alt="Perfil del terreno: el enlace no pasa" width="32%"/>
</p>

- **Cobertura según el relieve**: con un toque largo sobre un nodo al que le cargaste la antena, se
  pinta la señal que le llegaría a alguien de mano en 25 km a la redonda, de violeta (al límite) a
  amarillo (fuerte). Lo que queda sin pintar es sombra detrás de los cerros o demasiado lejos. La altura
  de la antena puede salir sola del GPS del nodo.
- **Perfil del terreno** entre vos y cualquier nodo: el corte del relieve, la línea de vista, la zona de
  Fresnel (las punteadas) y si el enlace **pasa, está al límite o no pasa**, con el margen en dB. Usa
  el relieve del SRTM (≈30 m), que se baja por zonas y queda guardado.
- **Monte y ciudad**: la cobertura y el perfil tienen en cuenta qué hay sobre el suelo (ESA WorldCover
  y la altura de copas de ETH). Por ahora, provincia de Córdoba.
- **Antenas compartidas**: cargá la antena de **tu** nodo y la app se la pasa al grupo por el canal
  privado. Los demás la usan sola para el perfil y el alcance.
- **Mediciones reales**: cada paquete que llega directo se guarda con las dos posiciones y la señal
  (solo en el teléfono). El botón **MED** muestra dónde hubo señal de verdad, y en Ajustes → App se
  comparan con el modelo o se exportan a CSV.

Son estimaciones: una antena adentro de un edificio, o al lado de una PC que mete ruido, puede perder
20 dB que el cálculo no conoce.

## Mensajes

<p align="center">
  <img src="img/chat.png" alt="Chat del grupo con respuestas y saltos" width="32%"/>
</p>

Al grupo, al canal público y directos. Debajo de cada mensaje tuyo ves en qué anda:

- **en el nodo, saliendo…**: tu nodo lo tiene y lo está mandando;
- **✓ lo repitió X**: otro nodo lo oyó y lo repitió (en uno directo, todavía en camino);
- **✓✓ recibido**: en un mensaje directo, el otro nodo confirmó que le llegó;
- **nadie lo repitió ni lo confirmó**: no salió de tu zona; en los directos la app reintenta sola.

En el grupo no hay "recibido": la radio no avisa quién lo leyó, solo que alguien lo repitió. Tocá el
estado para ver la explicación. Cada mensaje dice
cuántos **saltos** dio ("directo", "2 saltos"…). Mantené apretado un mensaje para **responderlo**.
Llegan notificaciones con la app cerrada o la pantalla apagada: la conexión sigue en segundo plano y se
reconecta sola.

## Grupos

<p align="center">
  <img src="img/grupo.png" alt="Pestaña Grupo con el QR para sumar a otros" width="32%"/>
</p>

En dos toques crea un canal privado con clave AES-256 y lo comparte por **QR**, en el formato estándar
de Meshtastic (sirve también con la app oficial). La app lo arma como recomienda Meshtastic:

- **Canal principal = privado del grupo**: la posición y la telemetría salen por ahí, cifradas.
- **Secundario = canal público** (LongFast), para hablar con gente de afuera.
- **Slot de frecuencia fijo** (el 20 en ANZ con LongFast), para que los nodos públicos nos sigan oyendo
  y repitiendo aunque el grupo tenga otro nombre.

Un nodo cuenta como **del grupo** cuando se lo oyó por el canal privado, es decir, cuando tiene la
clave. Los demás se muestran como repetidores.

**Varios grupos a la vez**: el mismo nodo puede estar en el grupo de la familia y en el del trabajo. Al
escanear el QR de otro grupo, la app ofrece **sumarlo** o reemplazar todo. Cada grupo tiene su QR, su
chat y sus miembros. En **Ajustes → Nodo → Posición → Ubicación por grupo** elegís para cada uno
**exacta**, **aproximada** (≈ 90 m a ≈ 6 km) o **apagada**. El nodo manda su posición solo por un canal;
a los demás grupos se la manda la app mientras está conectada, y el nodo la redondea según lo que
elegiste.

**Tu ubicación es tuya.** La primera vez que te conectás, la app pregunta si querés compartirla con el
grupo, y no manda nada hasta que digas que sí. En los grupos que sumás después, mandarla sola arranca
apagado: lo prendés en la pestaña **Grupo** con el interruptor de cada uno. Los datos de la app no se
copian a las copias de seguridad de Android.

## Mapas sin conexión

<p align="center">
  <img src="img/cuadricula.png" alt="Cuadrícula de mapas sin conexión" width="32%"/>
</p>

En Ajustes → App → Mapas sin conexión hay una cuadrícula sobre el mapa: **verde** lo bajado,
**amarillo** lo que se está bajando, **naranja** lo que está a medias y **rojo** lo que falta. Tocás los
cuadrantes que querés y se baja todo junto: el relieve y, si la fuente lo permite, el mapa.

El mapa respeta las reglas de OpenStreetMap: no baja zonas enteras de sus servidores. Para usarlo sin
conexión en zonas grandes, se importa un `.mbtiles` o se pone un servidor de mapas propio.

## Modo día

<p align="center">
  <img src="img/modo-dia.png" alt="Modo día: mapa" width="32%"/>
  &nbsp;
  <img src="img/modo-dia-nodos.png" alt="Modo día: lista de nodos" width="32%"/>
</p>

En Ajustes → App → Apariencia: **Noche** (oscura y sin brillos), **Día** (clara, para leer al sol) o
**Auto**. Cada color tiene un solo trabajo: blanco para leer y tocar, cian para vos, naranja para lo que
pide atención.

## Y además

- **Posición del celular** al grupo a través del nodo, para nodos sin GPS.
- **Ajustes del nodo conectado**, en pestañas: Nodo, LoRa, App y Acerca de. Avisa si algo quedó mal
  configurado (por ejemplo, la radio en modo manual, que deja de ver a los nodos ajenos).
- **Nodos Calandria**: reconoce los [Calandria MK1 epaper](https://github.com/proto-hommer/calandria-mk1-epaper)
  y avisa si su firmware está al día.
- **Mensajes rápidos** del nodo ("OK", "Voy", "Llegué"…), que se mandan desde la pantalla del nodo.
- **Se actualiza sola** desde los releases de este repo, verificando la firma.

## Con qué nodos anda

Con **cualquier nodo Meshtastic que tenga Bluetooth**: Heltec, LilyGO (T-Beam, T-Echo, T-Deck), RAK,
Seeed, ThinkNode, Station G2 y el resto de los modelos que conoce Meshtastic, en cualquier región.
Conviene firmware **2.5 o más nuevo**: la app avisa si el del nodo es más viejo.

Probada en un Motorola moto e22 (Android 12) con un Seeed XIAO ESP32-S3 + Wio-SX1262 y un Calandria MK1
epaper, en la región ANZ (Argentina). Por ahora **solo por Bluetooth**: los nodos que solo se conectan
por WiFi o USB todavía no.

## Palabras que vas a ver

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

## Las versiones de la familia Calandria

La app y el MK1 no dependen uno del otro, así que cada uno lleva su propio número, **X.Y.Z**: **Z** sube
con los arreglos, **Y** con funciones nuevas y **X** con un cambio grande. El MK1 va por la **0.x**
porque todavía es alpha. Su firmware es Meshtastic **2.8.3** con los cambios del Calandria encima; la app
lee la versión del Calandria y avisa si está al día.

## Cómo se hizo

Por etapas, compilando y probando cada una en un teléfono real: Bluetooth, grupo, mensajes, posición
del celular y mapa offline. Después vinieron la interfaz tipo HUD, el estimador de alcance, todas las
regiones y placas, la marca con la intro animada y, desde la 2.0, una interfaz más sobria.

Algunas cosas que salieron en el camino:

- **El canal 0 no siempre es "el grupo".** El nodo deja en canal 0 a los nodos de los que nunca recibió
  el nombre, y los directos cifrados con clave pública también llegan con canal 0. Por eso la app solo
  cuenta como del grupo a quien se oyó por el canal privado de verdad.
- **La marca se genera sola**: el ícono, los logos y la intro salen de un único `marca.svg`, con un
  script (ver [`assets/brand/README.md`](../assets/brand/README.md)).

La calandria es un pájaro cantor de acá. En el logo está dibujada como una malla de nodos conectados, y
el ojo es el nodo principal.
