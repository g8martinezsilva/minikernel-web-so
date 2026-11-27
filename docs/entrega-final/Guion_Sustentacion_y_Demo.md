# Guion de sustentación y demo en vivo — Minikernel Web (Entrega final)

Duración sugerida: 15 minutos (10 de exposición + demo, 5 de preguntas). Cada integrante domina el módulo que presenta, pero todos deben poder responder sobre la arquitectura.

## Preparación (antes de entrar)
1. `cd backend` y `mvn spring-boot:run` (alternativa sin Maven: compilar y ejecutar `edu.udistrital.minikernel.dev.DevServer`). Abrir `http://localhost:8080`.
2. Para partir de cero: iniciar sesión como `root` / `root123` → pestaña Seguridad → «Restablecer base de datos».
3. Tener abierto el PDF del informe en la figura de arquitectura (Fig. 1).
4. Credenciales: `root/root123`, `user/user123`, `guest/guest`.

## Reparto y texto sugerido
| Min | Quién | Tema |
|---|---|---|
| 0–2 | Gabriela | Problema, arquitectura de microkernel (Fig. 1), qué hace y qué NO hace el núcleo |
| 2–5 | Kaleth | Procesos y Memoria + demo A |
| 5–8 | Carol | Archivos y E/S + demos B y C |
| 8–10 | Camilo | Seguridad, persistencia, pruebas + demo D |

**Gabriela (apertura).** «El núcleo solo tiene reloj, planificador, enrutador de mensajes e interrupciones. Procesos, memoria, archivos, E/S y seguridad son servidores que solo se hablan con `IPCMessage` a través del núcleo. La interfaz nunca llama a un servidor: la capa Api convierte cada clic en un mensaje.» Mostrar el log de IPC (pestaña Registros) mientras se crea un proceso: se ve `PROC_CREATE → MEM_ALLOC → MEM_ALLOC_REPLY`.

## Demo A — Planificación, PCB y fragmentación (Kaleth)
1. Pestaña Procesos, iniciar sesión como root. Planificador: Round Robin, quantum 3, cambio de contexto 1.
2. Crear 3 procesos (ráfagas 10, 12, 7; memoria 200/300/150). Dar «Ejecutar» a 3 ticks/s. Señalar el Gantt con las franjas grises del cambio de contexto y la tabla PCB (PC, ACC, CPU, restante cambian).
3. Cambiar a SRTF y repetir; comparar espera media (tabla de métricas).
4. Pestaña Memoria: pasar a dinámica, First-Fit y luego Best-Fit con la misma secuencia; mostrar que Best-Fit deja menor fragmentación externa.
**Pregunta probable:** «¿Por qué SRTF da menor espera?» → es óptimo para el tiempo medio de espera; contrapartida: inanición de procesos largos.

## Demo B — Sistema de archivos FAT vs inodos (Carol)
1. Pestaña Archivos → formatear **FAT**, bloque 64, 48 bloques. Crear `/tmp/a.bin`, escribir 5 bloques (320 caracteres). Mostrar la tabla FAT con la cadena y `EOF`.
2. Formatear **Inodos**, bloque 64. Crear `/home/user/datos.txt` con 640 caracteres: 10 bloques = 8 directos + 2 indirectos + 1 bloque de índices (borde punteado en el mapa).
3. Crear y borrar archivos hasta que aparezca «Archivos fragmentados» > 0.
**Pregunta probable:** «¿Qué ventaja tiene el inodo?» → acceso directo a los primeros 8 bloques sin recorrer la cadena; FAT debe recorrer la cadena (o tenerla en memoria).

## Demo C — Brazo del disco, DMA e interrupción (Carol)
1. Pestaña E/S → «Comparar algoritmos» con los valores por defecto: FCFS 640, SSTF 236, SCAN 331, C-SCAN 382 cilindros. Explicar el gráfico.
2. Con un proceso largo en ejecución (PID 1): «Iniciar DMA» PID 1, DISCO, 24 KB. En Procesos aparece **BLOQUEADO (DMA)** mientras otros procesos siguen usando la CPU. Dar ticks: la tabla de interrupciones suma la IRQ 14 y el proceso vuelve a LISTO por `IO_DONE`.
3. Sockets: abrir 8080 con PID 2, enviar a 8080 «ping», recibir; mostrar que la IRQ 11 aumenta.
**Pregunta probable:** «¿Dónde está el DMA liberando a la CPU?» → el controlador copia KB por tick sin ocupar la CPU; el proceso solo espera la interrupción.

## Demo D — Seguridad, auditoría y persistencia (Camilo)
1. Salir y entrar como `guest`: leer `/readme.txt` funciona; escribir y crear proceso se deniegan con el motivo (rol GUEST sin permiso).
2. Entrar como `user`: crear proceso; intentar «Formatear» → denegado. Usar `su` con clave incorrecta (falla, se audita) y luego correcta.
3. Como root: crear usuario `ana`; pestaña Seguridad → Auditoría → filtrar por `ACCESO_DENEGADO`.
4. **Persistencia:** detener el servidor (Ctrl+C), volver a iniciar, entrar como root: `ana`, los archivos y la auditoría siguen ahí (archivo `data/minikernel.mv.db`).
**Pregunta probable:** «¿Cómo se guarda la contraseña?» → SHA-256 con sal aleatoria por usuario; nunca viaja al cliente.

## Cierre (Camilo, 30 s)
«105 pruebas automáticas del backend y 24 de interfaz; ningún servidor importa a otro (se verifica en una prueba). Desviaciones documentadas: REST con sondeo en vez de WebSocket, JDBC en vez de JPA, formularios en vez de modales.»

## Preguntas difíciles y respuestas cortas
- **¿Es realmente un microkernel si todo corre en un proceso Java?** Es una simulación de la arquitectura: la separación es lógica y se hace cumplir por diseño (paquetes sin dependencias cruzadas y comunicación solo por mensajes), no por protección de hardware.
- **¿Por qué los servidores no son hilos?** Para que la ejecución sea determinista y reproducible (misma carga, misma traza); un hilo por servidor haría las trazas no reproducibles.
- **¿Qué pasa si dos usuarios usan la web a la vez?** Cada sesión (cabecera `X-Session`) tiene su propio Kernel, servidores y datos persistidos.
- **¿Por qué JDBC y no JPA?** Para poder verificar la capa de datos sin el framework; los servidores solo conocen la interfaz `Store`, así que cambiarla por JPA no los afecta.
- **¿Qué falta?** WebSocket para empujar eventos, más políticas de asignación de bloques, varios discos.
