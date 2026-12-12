<p align="center"><img src="docs/img/banner.png" alt="CalandriApp: mesh, LoRa, offline" width="100%"/></p>

**Tu grupo en el mapa y mensajes entre todos, donde no hay señal de celular.**
Una app Android para nodos Meshtastic, pensada para salir al campo: sin cuentas, sin nube y sin internet.

Versión **2.5.0** | Android 8 o más nuevo | *powered by Meshtastic®*

[![Descargar APK](https://img.shields.io/github/v/release/proto-hommer/calandriapp?label=descargar%20APK&color=2ea44f)](https://github.com/proto-hommer/calandriapp/releases/latest)

<p align="center">
  <img src="docs/img/mapa-noche.png" alt="Mapa con el grupo, los repetidores, rastros y waypoints" width="24%"/>
  &nbsp;
  <img src="docs/img/chat.png" alt="Chat del grupo con respuestas y saltos" width="24%"/>
  &nbsp;
  <img src="docs/img/ir-a.png" alt="Ruta a pie hasta un nodo, por senderos" width="24%"/>
  &nbsp;
  <img src="docs/img/perfil-pasa.png" alt="Perfil del terreno: el enlace pasa" width="24%"/>
</p>

* * *

<a id="en-dos-minutos"></a><a id="si-recien-llegas"></a>
<p><img src="docs/img/titulos/en-dos-minutos.png" alt="En dos minutos" width="100%"/></p>

- Un **nodo** es una radio chiquita, del tamaño de una caja de fósforos, que manda mensajes de texto y
  tu posición **sin internet y sin señal de celular**.
- Los nodos se **repiten los mensajes entre ellos**: si tu amigo está lejos, el mensaje llega saltando
  de nodo en nodo. Llegan de 1 a 5 km en la ciudad y mucho más desde un cerro.
- **Meshtastic** es el programa libre que corre en esos nodos. Todos se entienden entre sí, sean de
  quien sean.
- **CalandriApp** es la app del celular: se conecta a tu nodo por Bluetooth y te muestra el mapa, el
  chat y a tu grupo.

Para usarla te hacen falta **un nodo Meshtastic de 915 MHz con Bluetooth** (Heltec, LilyGO, RAK, Seeed y
muchos más, o un [Calandria MK1](https://github.com/proto-hommer/calandria-mk1-epaper)) y un **celular
Android**. Los demás del grupo también necesitan su nodo, y pueden usar esta app o la oficial.

* * *

<p><img src="docs/img/titulos/por-que-calandriapp.png" alt="Por qué CalandriApp" width="100%"/></p>

La app oficial de Meshtastic es la referencia y hace muchísimo: configura todo, anda en iPhone y en la
web. Pero está pensada para configurar nodos. **CalandriApp está pensada para salir con un grupo**:

| Lo que necesitás en el campo | Con CalandriApp |
|---|---|
| **Armar el grupo** | Un toque crea el canal privado, con su clave, la frecuencia fija y el canal público de respaldo. Los demás se suman con un **QR**. En la oficial, cada canal se configura a mano. |
| **Ver quién es de los tuyos** | En el mapa, los del grupo se ven grandes y con su color. Los nodos de desconocidos quedan chiquitos y en gris, como repetidores, y se ocultan solos si no se los oye. |
| **Llegar hasta alguien** | **IR** te lleva por calles y senderos hasta un compañero o un punto del mapa, a pie, en bici o en auto, **sin señal**, y lo sigue si se mueve. |
| **Saber si te van a oír** | El **perfil del terreno** te dice si el enlace pasa, y la **cobertura** pinta hasta dónde llega un nodo según los cerros, el monte y la ciudad. |
| **Elegir quién ve dónde estás** | Ubicación **exacta, aproximada o apagada** para cada grupo, y la app se encarga de mandarla a todos. |
| **Usarla sin internet** | Mapas, relieve y rutas se bajan una vez y quedan en el teléfono. |
| **Privacidad** | Sin cuentas, sin nube, sin Google Play Services, sin analíticas. Todo queda en tu teléfono. |
| **Entenderla** | Cinco pestañas, palabras simples y un mapa que se lee de un vistazo. La configuración del nodo la hace la app. |

Es **compatible con la oficial**: el QR del grupo es el estándar de Meshtastic, así que cada uno usa la
app que prefiera.

* * *

<a id="descargar-e-instalar"></a>
<p><img src="docs/img/titulos/descargar-e-instalar.png" alt="Descargar e instalar" width="100%"/></p>

1. Bajá el `CalandriApp-2.5.0.apk` de la [última versión](https://github.com/proto-hommer/calandriapp/releases/latest).
2. Abrilo en el celular y dale permiso para **instalar apps de origen desconocido**.
3. Abrí CalandriApp, dale los permisos de **Bluetooth** y **ubicación**, tocá **BUSCAR** y
   **EMPAREJAR** tu nodo. El PIN por defecto es `123456`, o el que muestre la pantalla del nodo.
4. En **Grupo**, creá uno nuevo o escaneá el QR de alguien que ya lo tenga.

Listo: la próxima vez se conecta sola. Las actualizaciones llegan desde la misma app.

**Si no aparece el nodo:** en Android 8 a 11 prendé la **ubicación** del teléfono. Y cerrá la app oficial
u otra que lo esté usando: el nodo no se anuncia mientras está conectado a otra app.

**Importante:** el nodo siempre con la **antena puesta** mientras esté prendido. Transmitir sin antena
puede quemar la radio.

* * *

<p><img src="docs/img/titulos/que-hace.png" alt="Qué hace" width="100%"/></p>

Cada función, qué te resuelve y en qué se diferencia de hacerlo con la app oficial.

<table>
<tr>
<td width="28%"><img src="docs/img/mapa-noche.png" alt="Mapa con el grupo" width="100%"/></td>
<td>

### El mapa de tu grupo

Abrís la app y lo primero que ves es **dónde está cada uno**. Cada compañero tiene su color, el mismo
en el mapa y en el chat, con el rastro de por dónde anduvo y unas barritas que dicen qué tan bien se lo
oye. Si alguien deja de transmitir, su ícono se vuelve **naranja y dice hace cuánto** que no se sabe de
él. Los nodos de desconocidos quedan chiquitos y en gris, y desaparecen solos cuando no se los oye.

**Frente a la oficial:** ahí no hay diferencia entre los de tu grupo y los de cualquiera que pase
cerca: todos llevan el mismo tipo de marcador. Acá distinguís a tu gente de un vistazo, sin abrir nada.

</td>
</tr>
<tr>
<td><img src="docs/img/chat.png" alt="Chat del grupo" width="100%"/></td>
<td>

### Mensajes

Un chat como cualquier otro: al grupo, al canal público o directo a una persona. Cada mensaje muestra si
**llegó** y por cuántos **saltos** pasó. Si no llegó, lo reintenta. Mantenés apretado para responder, y
las notificaciones llegan aunque la app esté cerrada.

**Frente a la oficial:** lo mismo de base, pero cada persona con su color, el mismo que en el mapa,
para saber quién habla sin leer el nombre.

</td>
</tr>
<tr>
<td><img src="docs/img/ir-a.png" alt="Ruta hasta un nodo" width="100%"/></td>
<td>

### IR hasta alguien

Tocás **IR** sobre un compañero o un punto del mapa y la app te lleva **por calles y senderos**, a pie,
en bici o en auto, con giros anunciados como un navegador. Si la otra persona se mueve, la ruta la
sigue. Todo **sin señal de celular**: las rutas se calculan en el teléfono.

**Frente a la oficial:** no tiene navegación. Ves el punto en el mapa y te las arreglás para llegar, o
pasás la coordenada a otra app que necesita internet.

</td>
</tr>
<tr>
<td><img src="docs/img/perfil-pasa.png" alt="Perfil del terreno" width="100%"/></td>
<td>

### ¿Me van a oír desde acá?

El **perfil del terreno** dibuja el corte del relieve entre vos y otro nodo y te dice en criollo si el
enlace **pasa, está al límite o no pasa**. La **cobertura** pinta en el mapa hasta dónde llega un nodo
fijo según los cerros, el monte y la ciudad. Sirve para decidir dónde poner un repetidor o a qué loma
subir para tener señal.

**Frente a la oficial:** no tiene nada de esto. Hay que probar en el lugar o usar herramientas aparte
en la computadora.

</td>
</tr>
<tr>
<td><img src="docs/img/grupo.png" alt="Pestaña Grupo con el QR" width="100%"/></td>
<td>

### Armar el grupo

Con **un toque** se crea el canal privado del grupo, con su clave secreta, la frecuencia fija y el canal
público de respaldo, todo como recomienda Meshtastic. Los demás se suman **escaneando un QR**. Podés
estar en varios grupos a la vez (la familia, el trabajo) y elegir en cada uno si ven tu ubicación
exacta, aproximada o ninguna.

**Frente a la oficial:** el QR es el mismo, pero armar el grupo es a mano, canal por canal: nombre,
clave, cuál va primero, la frecuencia. Si algo queda mal, los del grupo no se ven entre sí.

</td>
</tr>
<tr>
<td><img src="docs/img/ficha-nodo.png" alt="Ficha de un nodo" width="100%"/></td>
<td>

### La ficha de cada nodo

Tocás a alguien y ves todo junto: hace cuánto se lo oyó, cuánta batería tiene, a qué distancia y para
qué lado está. Desde ahí le escribís, vas hacia él o ves el perfil. Con **Trazar ruta** ves por qué
repetidores pasan los mensajes y con qué señal, en colores (verde, amarillo, rojo) y dibujado en el mapa.

**Frente a la oficial:** la información está, pero repartida en listas y números. Acá está pensada para
responder rápido "¿dónde está y cómo llego?".

</td>
</tr>
<tr>
<td><img src="docs/img/administrar.png" alt="Administrar un nodo a distancia" width="100%"/></td>
<td>

### Administrar un nodo a distancia (nuevo en 2.5)

El repetidor del techo, el del cerro o el nodo de un familiar se configuran **desde tu celular, por
radio**, sin subir ni ir hasta donde está. Una sola vez, conectado a ese nodo, en Ajustes → Nodo →
**Administradores** elegís de la lista del grupo quién lo puede administrar (hasta 3). Después, desde
la ficha del nodo → Más → **Administrar**, le cambiás el nombre, el rol, qué repite, los saltos, la
potencia, cada cuánto manda la posición, le fijás la posición o lo reiniciás. Va cifrado de punta a
punta con las llaves de los nodos.

La región, el modo de la radio y los canales **no** se tocan a distancia, a propósito: si quedan mal, el
nodo deja de oírte y hay que ir a buscarlo. Así no hay forma de dejarlo colgado.

**Frente a la oficial:** la oficial también lo permite, pero hay que copiar y pegar la llave pública en
base64 y entrar a un menú con todas las opciones juntas. Acá elegís a la persona de una lista y ves
solo lo que tiene sentido cambiar de lejos.

</td>
</tr>
<tr>
<td><img src="docs/img/cuadricula.png" alt="Mapas sin conexión" width="100%"/></td>
<td>

### Sin internet de verdad

Antes de salir tocás los cuadrantes de la zona en una grilla y se bajan el mapa, el relieve y las rutas.
Después, en el campo, **todo anda sin datos**: mapa, navegación, perfil y cobertura.

**Frente a la oficial:** también puede guardar zonas del mapa, pero nada más: sin rutas ni relieve,
porque no tiene navegación ni perfil.

</td>
</tr>
<tr>
<td><img src="docs/img/modo-dia.png" alt="Modo día" width="100%"/></td>
<td>

### Hecha para usar afuera

**Modo día** claro para leer a pleno sol y **modo noche** oscuro que no encandila. Botones grandes, pocas
pantallas y avisos cuando algo del nodo quedó mal configurado. Si tu nodo no tiene GPS, la app le
**presta la posición del celular**.

</td>
</tr>
</table>

Más detalle de cada cosa, con capturas, en la **[guía completa](docs/guia.md)**.

* * *

<p><img src="docs/img/titulos/todas-las-pantallas.png" alt="Todas las pantallas" width="100%"/></p>

Para chusmear cómo se ve cada parte de la app. Las capturas usan un grupo de ejemplo inventado.

<table>
<tr><td align="center" width="33%"><img src="docs/img/mapa-noche.png" alt="Mapa del grupo" width="100%"/><br/><sub>Mapa del grupo</sub></td><td align="center" width="33%"><img src="docs/img/nodos.png" alt="Lista de nodos" width="100%"/><br/><sub>Lista de nodos</sub></td><td align="center" width="33%"><img src="docs/img/ficha-nodo.png" alt="Ficha de un nodo" width="100%"/><br/><sub>Ficha de un nodo</sub></td></tr>
<tr><td align="center" width="33%"><img src="docs/img/chat.png" alt="Mensajes" width="100%"/><br/><sub>Mensajes</sub></td><td align="center" width="33%"><img src="docs/img/grupo.png" alt="Grupo y QR" width="100%"/><br/><sub>Grupo y QR</sub></td><td align="center" width="33%"><img src="docs/img/waypoint.png" alt="Waypoint" width="100%"/><br/><sub>Waypoint</sub></td></tr>
<tr><td align="center" width="33%"><img src="docs/img/ir-a.png" alt="IR: la ruta" width="100%"/><br/><sub>IR: la ruta</sub></td><td align="center" width="33%"><img src="docs/img/navegacion.png" alt="IR: navegación guiada" width="100%"/><br/><sub>IR: navegación guiada</sub></td><td align="center" width="33%"><img src="docs/img/alcance.png" alt="Cobertura" width="100%"/><br/><sub>Cobertura</sub></td></tr>
<tr><td align="center" width="33%"><img src="docs/img/perfil-pasa.png" alt="Perfil: pasa" width="100%"/><br/><sub>Perfil: pasa</sub></td><td align="center" width="33%"><img src="docs/img/perfil-no-pasa.png" alt="Perfil: no pasa" width="100%"/><br/><sub>Perfil: no pasa</sub></td><td align="center" width="33%"><img src="docs/img/cuadricula.png" alt="Mapas sin conexión" width="100%"/><br/><sub>Mapas sin conexión</sub></td></tr>
<tr><td align="center" width="33%"><img src="docs/img/administrar.png" alt="Administrar a distancia" width="100%"/><br/><sub>Administrar a distancia</sub></td><td align="center" width="33%"><img src="docs/img/administradores.png" alt="Administradores" width="100%"/><br/><sub>Quién te puede administrar</sub></td><td align="center" width="33%"></td></tr>
<tr><td align="center" width="33%"><img src="docs/img/ajustes.png" alt="Ajustes" width="100%"/><br/><sub>Ajustes</sub></td><td align="center" width="33%"><img src="docs/img/modo-dia.png" alt="Modo día: mapa" width="100%"/><br/><sub>Modo día: mapa</sub></td><td align="center" width="33%"><img src="docs/img/modo-dia-nodos.png" alt="Modo día: nodos" width="100%"/><br/><sub>Modo día: nodos</sub></td></tr>
</table>

* * *

<p><img src="docs/img/titulos/simple-de-usar.png" alt="Simple de usar" width="100%"/></p>

La app oficial muestra **todo lo que el nodo puede hacer**: decenas de opciones de radio, módulos y
roles. Está bien para quien arma y prueba nodos, pero al que solo quiere salir con su grupo lo marea.
CalandriApp hace al revés: **muestra lo que necesitás en el campo y se encarga del resto**.

- **Cinco pestañas y nada más:** Mapa, Nodos, Mensajes, Grupo y Ajustes.
- **Se configura sola:** al crear o sumarte a un grupo deja el nodo listo. No hace falta saber qué es
  un PSK, un slot o un preset.
- **Palabras de todos los días**, en castellano: "hace 5 min", "directo", "pasa", "no pasa".
- **Te avisa si algo anda mal** (el firmware viejo, la radio mal configurada, alguien que no se oye hace
  rato) y te dice qué hacer.
- **Se conecta sola** cada vez que la abrís, y sigue conectada en segundo plano.
- **Se actualiza sola** desde la misma app.

Y si alguien del grupo prefiere la oficial, no pasa nada: **son compatibles**.

* * *

<p><img src="docs/img/titulos/privacidad.png" alt="Privacidad" width="100%"/></p>

- Mensajes, rastros, waypoints y antenas quedan **solo en tu teléfono**.
- Tu posición le llega a cada grupo **cifrada** y con la precisión que elegiste. Por el canal público,
  por defecto, no sale.
- A internet solo salen los mapas y el relieve (si tenés "usar internet" prendido), los datos de rutas
  cuando los pedís y una consulta a GitHub para ver si hay versión nueva (se apaga en Ajustes → Acerca de).
  Las actualizaciones solo se instalan si tienen la misma firma y coinciden con su SHA-256.

* * *

<p><img src="docs/img/titulos/la-familia-calandria.png" alt="La familia Calandria" width="100%"/></p>

| Proyecto | Qué es | Última versión |
|---|---|---|
| **CalandriApp** (este repo) | La app Android. Anda con **cualquier** nodo Meshtastic con Bluetooth. | [![app](https://img.shields.io/github/v/release/proto-hommer/calandriapp?label=&color=2ea44f)](https://github.com/proto-hommer/calandriapp/releases/latest) |
| [**Calandria MK1 epaper**](https://github.com/proto-hommer/calandria-mk1-epaper) | Un nodo de bolsillo con pantalla e-paper, hecho a mano. | [![mk1](https://img.shields.io/github/v/release/proto-hommer/calandria-mk1-epaper?label=&color=ff7a2f)](https://github.com/proto-hommer/calandria-mk1-epaper/releases/latest) |
| [**Calandria MK2**](https://github.com/proto-hommer/calandria-mk2) | Un nodo de mano con pantalla OLED, GPS y perilla, a batería 18650. | [![mk2](https://img.shields.io/github/v/release/proto-hommer/calandria-mk2?include_prereleases&label=&color=ff7a2f)](https://github.com/proto-hommer/calandria-mk2/releases) |
| [**Calandria Base**](https://github.com/proto-hommer/calandria-base) | La página web para un nodo fijo conectado a una PC, con chat, mapa y un bot de IA local. | alpha |
| [**Calandria Flasher**](https://github.com/proto-hommer/calandria-flasher) | Para instalarle el firmware a los nodos Calandria desde el navegador. | [abrir](https://proto-hommer.github.io/calandria-flasher/) |

* * *

<p><img src="docs/img/titulos/compilar-desde-el-codigo.png" alt="Compilar desde el código" width="100%"/></p>

Hace falta Android Studio, o su JDK, y el submódulo de los protobufs de Meshtastic:

```
git clone --recurse-submodules https://github.com/proto-hommer/calandriapp.git
cd calandriapp
./gradlew assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/`. Para firmarla con tu propia clave, ver el comentario en
`app/build.gradle.kts`.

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
