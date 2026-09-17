# Cómputo, la Moneda del Futuro: Construyendo una red global de procesamiento efímero

## Resumen
El presente trabajo establece las bases teóricas y arquitectónicas para un ecosistema descentralizado de cómputo donde la capacidad de procesamiento ociosa de dispositivos cotidianos se transforma en un activo económico transaccionable. El modelo abarca el ciclo de vida completo de la ejecución distribuida: desde la detección y aislamiento estático de flujos computacionales en tiempo de compilación, pasando por la orquestación y enrutamiento inteligente hacia nodos efímeros heterogéneos, hasta la ejecución opaca, validación de integridad de datos y recompensa económica mediante registros criptográficos. Sin entrar en implementaciones rígidas de bajo nivel, se postula un marco agnóstico que elimina la necesidad de infraestructura centralizada pesada, convirtiendo la red de clientes en un procesador multi-núcleo distribuido sustentado por incentivos financieros.

---

# 1. Introducción y Marco Teórico

## 1.1 El Paradigma del Cómputo Efímero Descentralizado
La expansión de la era digital ha posicionado a la capacidad de procesamiento no solo como un recurso técnico, sino como una **divisa económica fundamental**. Tradicionalmente, la satisfacción de demandas computacionales crecientes ha dependido de la centralización en grandes centros de datos (*Data Centers*). Este modelo presenta limitaciones estructurales: altos costos de infraestructura, cuellos de botella en la disponibilidad geográfica y una marcada dependencia de proveedores de nube centralizados (*Cloud Lock-in*).

Frente a este escenario, existe una cantidad masiva de **potencia de cálculo ociosa** distribuida en dispositivos de uso cotidiano (computadoras personales, dispositivos móviles y estaciones de trabajo). El presente trabajo propone un marco teórico para transformar esta capacidad latente en una *supercomputadora distribuida y efímera*, donde la unidad de procesamiento se abstrae y transacciona como un activo económico en tiempo real.

## 1.2 Motivaciones Fundamentales
El diseño del protocolo se fundamenta en cuatro pilares de eficiencia, adopción y seguridad:

1. **Transparencia en el Desarrollo (Transparencia Algorítmica):** El desarrollo de software distribuido tradicionalmente exige un rediseño explícito de la arquitectura del código. Este sistema postula que el compilador o el motor de análisis estático debe ser capaz de identificar y aislar autónomamente las unidades mínimas de ejecución (*Pure Compute Kernels*) dentro de una aplicación monolítica estándar, eliminando la fricción de reescritura de lógica de negocio.
2. **Desacople de Infraestructura Compleja (Zero-Overhead Setup):** La ejecución distribuida actual suele requerir el despliegue de contenedores pesados (e.g., Docker), orquestadores (Kubernetes) o herramientas de aprovisionamiento de infraestructura (Terraform). Propone un entorno de ejecución de cero configuración end-to-end (e2e), donde las unidades de cómputo sean artefactos livianos, aislados y portables.
3. **Privacidad por Diseño (Zero-Knowledge Context):** Enviar un proceso completo o un conjunto de datos intacto a un nodo externo expone la semántica del algoritmo y la confidencialidad de la información. El marco define la fragmentación de código y datos: el *worker* receptor solo ejecuta una fracción aislada y opaca del cálculo total, siendo incapaz de interpretar la naturaleza o el propósito de la tarea procesada.
4. **Incentivación Económica y Revalorización del Hardware Existente:** El modelo establece una capa de incentivos donde cualquier usuario puede poner a disposición su hardware existente a cambio de una compensación económica. Esto democratiza el acceso a la potencia de cálculo masiva al tiempo que incentiva la adquisición y mantenimiento de hardware de consumo general mediante la monetización de su tiempo ocioso.

## 1.3 Objetivos del Marco Teórico
A diferencia de las redes P2P tradicionales o los proyectos de cómputo voluntario (e.g., BOINC), este protocolo busca formalizar:
* Un modelo analítico de viabilidad ($\mathcal{R} > 1$) que determine dinámicamente cuándo la exportación de un bloque genera una ganancia neta en tiempo de ejecución.
* Garantías de aislamiento estricto en el *sandbox* del nodo ejecutante sin comprometer el rendimiento.
* Un esquema de consenso económico con incentivos, reputación y penalizaciones que aseguren el comportamiento honesto de los nodos en un entorno *trustless*.

---

# 2. Formulación Matemática y Modelo de Costo Adaptativo ($\mathcal{R}$)

## 2.1 El Ratio de Costo Computacional ($\mathcal{R}$)
Para garantizar que la distribución de un bloque de código no genere regresiones de rendimiento respecto a la ejecución monolítica, definimos el Ratio de Costo Computacional ($\mathcal{R}$) como:

$$\mathcal{R} = \frac{T_{\text{local}}}{T_{\text{overhead}} + T_{\text{red}} + T_{\text{validación}}}$$

* **Si $\mathcal{R} \le 1$:** El orquestador cancela la exportación y ejecuta el módulo PCK localmente de forma monolítica.
* **Si $\mathcal{R} > 1$:** La aceleración distribuida justifica la sobrecarga de red y orquestación.

## 2.2 Descomposición de Tiempos y Latencia Operativa
El tiempo total del ciclo de vida distribuido se desglosa como:

$$T_{\text{distribuido}} = T_{\text{prep}} + T_{\text{serialización}} + T_{\text{RTT}} + \frac{S_{\text{payload}}}{B_{\text{net}}} + T_{\text{queue}} + \frac{C_{\text{ops}}}{P_{\text{worker}}} + T_{\text{val}}$$

Donde:
* $T_{\text{prep}}$: Tiempo de análisis, segmentación en *chunks* y empaquetado del payload.
* $T_{\text{serialización}}$: Tiempo de conversión de estructuras de datos a buffers binarios.
* $T_{\text{RTT}}$: Latencia de ida y vuelta (*Round-Trip Time*) en el canal de comunicación.
* $S_{\text{payload}} / B_{\text{net}}$: Tamaño del payload transmitido dividido entre el ancho de banda efectivo de la red.
* $T_{\text{queue}}$: Latencia de inicialización del *sandbox* (instanciación de WASM en el *worker*).
* $C_{\text{ops}} / P_{\text{worker}}$: Operaciones requeridas por el PCK divididas por la potencia computacional efectiva del *worker*.
* $T_{\text{val}}$: Tiempo dedicado a la comprobación de integridad y consenso de los resultados retornados.

## 2.3 Densidad Computacional y Amortización por Lotes
La viabilidad de exportar un PCK depende de la Relación de Densidad Computacional ($\mathcal{D}$):

$$\mathcal{D} = \frac{C_{\text{ops}}}{S_{\text{payload}}}$$

Para tareas con baja densidad (donde el costo de red domina el cálculo), el orquestador aplica un **Factor de Agrupamiento por Lotes ($K$)**, empaquetando $K$ unidades de datos para amortizar la latencia fija:

$$\mathcal{R}_{\text{batch}} = \frac{K \cdot T_{\text{local}}}{T_{\text{prep}} + T_{\text{serialización}} + T_{\text{RTT}} + \frac{K \cdot S_{\text{payload}}}{B_{\text{net}}} + T_{\text{queue}} + \frac{K \cdot C_{\text{ops}}}{P_{\text{worker}}} + T_{\text{val}}}$$

## 2.4 Algoritmo de Orquestación Dinámica e Híbrida
Un monitor dinámico en el nodo emisor mide el estado de la red frente a la capacidad de procesamiento local. Se define el coeficiente de asignación local $\alpha \in [0, 1]$:

$$\alpha = 1 - \min\left(1, \frac{N_{\text{workers\_disponibles}} \cdot \mathcal{R}_{\text{promedio}}}{N_{\text{total\_chunks}}}\right)$$

* **Si $\alpha \to 0$:** La red es abundante y rápida; el software actúa predominantemente como un orquestador pasivo.
* **Si $\alpha \to 1$:** La red se degrada o es costosa; el software ejecuta los módulos PCK importados localmente.

## 2.5 Protocolo de Comunicación de Cero-Copia (*Zero-Copy ByteData*)
Para minimizar $T_{\text{serialización}}$, la interacción entre el monolito, la red y las librerías PCK se realiza mediante **diseños de memoria binaria plana alineada**. Al ser recibido por el *worker*, el buffer se asigna directamente al espacio de memoria lineal del entorno de ejecución (e.g., WASM `Memory.buffer`), logrando un acceso directo de tiempo constante $\mathcal{O}(1)$.

---

# 3. Aislamiento de Flujos y Abstracción en Tiempo de Compilación

## 3.1 Criterios de Selección y Definición de PCK
Un *Pure Compute Kernel* (PCK) se define por sus restricciones operativas invariantes:
1. **In-Memory Execution (Cero-E/S):** Prohibición absoluta de lecturas/escrituras en disco, llamadas al sistema (*syscalls*) o sockets de red salientes dentro del *kernel*.
2. **Determinismo Estricto:** A un input binario $B_{in}$, el PCK retorna exactamente el mismo output $B_{out}$ en cualquier nodo ejecutor.
3. **Autocontención de Dependencias:** El PCK incluye dentro de su binario la totalidad de la lógica necesaria para operar, sin dependencias dinámicas externas (`.so`, `.dll`).

## 3.2 Rust como Marco de Garantía de Seguridad y Memoria
El uso de Rust como *constraint* de referencia responde a:
* **Inviolabilidad de Memoria (*Ownership* y *Borrow Checker*):** Ausencia de condiciones de carrera, punteros nulos o lecturas fuera de límites (*buffer overflows*).
* **Gestión Eficiente de Recursos:** Destrucción determinista de búferes asignados al finalizar el cálculo para prevenir fugas de memoria (*memory leaks*).

## 3.3 Unidades Mínimas de División Unitaria (UMDU) y Batches
La **Unidad Mínima de División Unitaria (UMDU)** representa la menor fracción de datos coherente e indivisible dentro del dominio del problema (e.g., 1 frame en video, 1 ventana temporal en señales). Para optimizar el canal, el orquestador agrupa $K$ UMDUs en un único *payload* de procesamiento por PCK.

## 3.4 Esquema de Representación y Layout de Memoria de la UMDU
Para permitir la reconstrucción del conjunto de datos original en tiempo $\mathcal{O}(1)$, se especifica una cabecera binaria unificada y contigua (*ByteData Layout*):

```
0                   16                  24                  32                  40 (Bytes)
+-------------------+-------------------+-------------------+-------------------+
|  Task ID (16B)    |  UMDU Index (8B)  |  Total UMDUs (8B) | Payload Size (8B) |  <-- Header (40 Bytes)
+-------------------+-------------------+-------------------+-------------------+
|                                                                               |
|                            Payload Binary Data                                |  <-- Data Section
+-------------------------------------------------------------------------------+
```

* **Task ID (16 Bytes):** Identificador único del trabajo distribuido.
* **UMDU Index (8 Bytes):** Índice de secuencia absoluta de la unidad dentro del dataset global.
* **Total UMDUs (8 Bytes):** Cardinalidad total de unidades que componen la tarea.
* **Payload Size (8 Bytes):** Longitud exacta en bytes de la sección de datos adjunta.

## 3.5 Mecanismos de Extracción y Marcado de PCKs
El marco abarca dos enfoques:
* **Marcado Manual/Semiautomático (Marcadores/Macros Procedurales):** Delimitación explícita de bordes del PCK mediante atributos en el código fuente.
* **Extracción Automática (Análisis de AST):** Un pase de compilación detecta funciones puras y las abstrae automáticamente en librerías portables.

Ambos enfoques generan una **librería compilada portátil (WASM / módulo opaco)** e interfaces basadas en `ByteData`.

## 3.6 Invocación Opaca y Verificación Criptográfica Futura
Aunque inicialmente se usa WASM, el sistema propone un **invocador agnóstico de bajo nivel**. El *worker* actúa como un motor pasivo que recibe el `ByteData`, lo canaliza a través del módulo PCK y retorna el resultado procesado acompañado de una firma o sello criptográfico de ejecución.

---

# 4. Arquitectura de Red, Orquestación y Fragmentación de Datos

## 4.1 Abstracción de Concurrencia: La Capa de Delegación Transparente
El sistema reemplaza las primitivas nativas de hilos locales (e.g., `std::thread` o *runtimes* asíncronos en Rust) por una capa de delegación transparente. La invocación paralela mantiene una sintaxis estándar, pero redirige el cálculo a la red según el modo activo:
1. **Modo Local:** Tareas enviadas al *Thread Pool* de la CPU local.
2. **Modo Red Estricto:** Transferencia total hacia el Nodo Enrutador.
3. **Modo Mixto Adaptativo:** Ejecución paralela en CPU local y red distribuida con reasignación por estancamiento.

## 4.2 Desglose de Componentes del Sistema
* **Programa Emisor / Capa de Gestión Local:** Determina el modo de ejecución, asigna recompensas, transmite librerías PCK y *streams* de `ByteData`, y reambla el resultado final.
* **Nodo Enrutador (Orquestador y Marketplace):** Almacena en caché y distribuye librerías PCK; registra telemetría de *workers*; ejecuta subastas inversas para emparejar tareas según SLA y costo; arbitra disputas y distribuye recompensas.
* **Worker Efímero:** Nodo pasivo que registra sus tarifas, descarga el módulo PCK, ejecuta el cálculo en un entorno *in-memory* y retorna el `ByteData` resultante junto a una firma criptográfica.

## 4.3 Privacidad, Seguridad en RAM y Opacidad
* **Fragmentación Unitaria Opaca (*Zero-Knowledge Context*):** Al recibir solo UMDUs aisladas, el *worker* desconoce el propósito global del algoritmo.
* **Sandbox Estricto (*Zero-I/O Container*):** Confinamiento en entornos sin permisos de E/S en disco ni conexiones salientes no autorizadas.
* **Mitigación de RAM Dumps (`Zeroization`):** Implementación de borrado seguro de memoria, sobreescribiendo determinísticamente con ceros los búferes de entrada y procesamiento inmediatamente después de generar la respuesta.

---

# 5. Economía de Red, Reputación y Mitigación de Fraude

## 5.1 Libro Contable Distribuido (Ledger Autónomo) y Tokenómica
Los Nodos Enrutadores actúan simultáneamente como validadores de una blockchain nativa integrada:
* **Respaldo Real en Liquidez:** Cada token nativo emitido requiere el depósito equivalente de activos estables (USDT/USD).
* **Apreciación por Utilidad:** La oferta total de tokens es fija. A medida que se incrementa el volumen de cómputo demandado en la red, el valor intrínseco del token aumenta orgánicamente.

## 5.2 Sistema Dinámico de Reputación y Costo de Redundancia
Cada *worker* posee un Score de Reputación Criptográfico ($\mathcal{S}_w$) que determina el nivel de redundancia de validación ($N$) y las deducciones sobre su recompensa:

$$\text{Nivel de Redundancia } (N) = \begin{cases} 
3 \text{ o más}, & \text{si } \mathcal{S}_w < \mathcal{S}_{\text{umbral}} \\
2, & \text{si } \mathcal{S}_w \ge \mathcal{S}_{\text{umbral}}
\end{cases}$$

* **Baja Reputación / Nodo Nuevo ($N \ge 3$):** Redundancia múltiple obligatoria. El costo de validación se descuenta del margen del *worker* hasta consolidar un historial verificado.
* **Alta Reputación ($\mathcal{S}_w \ge \mathcal{S}_{\text{umbral}}$):** Validación dual ($N = 2$), maximizando la ganancia percibida por el *worker*.

## 5.3 Protocolo de Resolución de Discordancias y Arbitraje
1. **Consenso por Mayoría Simples:** En esquemas $N \ge 3$, se acepta el hash mayoritario, degradando el score de los nodos divergentes y aplicando *slashing*.
2. **Arbitraje Local del Enrutador (Empate 1 vs 1):** El Nodo Enrutador ejecuta el PCK sobre el `ByteData` dos veces en su propio entorno, recompensando al nodo coincidente y sancionando al incorrecto.
3. **Sanción por Código No-Determinista del Emisor:** Si las ejecuciones locales del enrutador arrojan outputs divergentes, se demuestra que el PCK del emisor no es determinista. Se cancela la tarea, se notifica al emisor y se cobra una multa debitada de su balance depositado.

## 5.4 Penalización Silenciosa (*Shadow Banning*)
Ante la detección de comportamiento malicioso o manipulación reiterada, el enrutador aplica un **descarte pasivo silencioso (*Shadow Ban*)**: la conexión del *worker* se mantiene activa, pero deja de recibir tareas remuneradas, impidiendo que el atacante reconozca los criterios del motor de detección de fraude.
