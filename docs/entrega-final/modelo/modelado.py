# -*- coding: utf-8 -*-
"""Fuente única de datos del Avance 1 (Minikernel).
De aquí salen las tablas, la matriz de trazabilidad, los diagramas de
actividad y el diagrama de clases, y se validan entre sí."""

# ----------------------------------------------------------------------------
# CLASES  (nombre, estereotipo, atributos, métodos, (columna, fila))
# ----------------------------------------------------------------------------
CLASES = [
    ("Scheduler", "", [
        "-algorithm: Algorithm", "-quantum: int", "-ctxSwitchTicks: int",
        "-readyQueue: List<PCB>", "-contextSwitches: long"],
        ["+configure(a, quantum, ctx)", "+enqueue(p: PCB)", "+remove(pid)",
         "-selectNext(): PCB", "-dispatch(p: PCB)", "+step(clock)"], (1, 0)),
    ("InterruptController", "", [
        "-vector: Map<int,Runnable>", "-pending: Deque<int>"],
        ["+register(irq, handler)", "+raise(irq: int)", "+dispatch()"], (3, 0)),
    ("Kernel", "", [
        "-clock: long", "-servers: Map<String,Server>", "-scheduler: Scheduler",
        "-irq: InterruptController"],
        ["+register(s: Server)", "+tick()", "+send(m: IPCMessage)",
         "-route(m: IPCMessage)", "+pump()",
         "+request(to, type, payload): IPCMessage", "+irqTable()"], (2, 0)),
    ("Server", "abstract", [
        "#name: String", "#inbox: Queue<IPCMessage>", "#kernel: Kernel"],
        ["+handle(m: IPCMessage)", "+onTick(clock)",
         "#send(to, type, payload)", "#reply(req, payload)",
         "#guard(req, res, op, owner, perms, cb)",
         "#audit(event, res, result)"], (2, 1)),
    ("IPCMessage", "", [
        "+id: long", "+sender: String", "+receiver: String", "+type: String",
        "+payload: Map<String,Object>", "+tick: long", "+corr: long"],
        ["+getInt(k, def): int", "+getStr(k, def): String"], (3, 1)),

    ("ProcessServer", "", [
        "-pcbTable: Map<int,PCB>", "-nextPid: int",
        "-semaphores: Map<String,Semaphore>", "-banker: BankerAlgorithm"],
        ["-create(m, user)", "-block(p, why)", "-makeReady(p)", "-kill(m)",
         "-ipcSend(m)", "-ipcRecv(m)", "-semWait(m)", "-semSignal(m)",
         "-dma(m)", "-ioDone(m)"], (0, 2)),
    ("MemoryServer", "", ["-manager: MemoryManager"],
        ["-requestAlloc(m)", "-requestFree(m)", "-access(m)", "-config(m)"], (1, 2)),
    ("FileServer", "", ["-fm: FileManager", "-store: Store"],
        ["+handle(m)", "-create(m, path)", "-persist()"], (2, 2)),
    ("IOServer", "", ["-drivers: Map<String,DeviceDriver>", "-dma: DMAController",
                      "-sockets: Map<int,Socket>"],
        ["-disk(m)", "-dmaRequest(m)", "-bind(m)", "-netSend(m)",
         "-netRecv(m)", "-config(m)"], (3, 2)),
    ("SecurityServer", "", [
        "-controller: SecurityController", "-store: Store", "-current: User"],
        ["-login(m)", "-logout(m)", "-su(m)", "-check(m)",
         "-record(event, res, result)", "-query(m)", "-createUser(m)"], (4, 2)),

    ("PCB", "", [
        "+pid: int", "+state: State", "+pc: int", "+sp: int", "+acc: int",
        "+priority: int", "+cpuTime: int", "+burst: int", "+memBase: int",
        "+memLimit: int", "+owner: String"],
        ["+saveContext()", "+restoreContext()"], (0, 3)),
    ("MemoryManager", "", [
        "-mode: Mode", "-fit: Fit", "-total: int", "-parts: List<Partition>"],
        ["+configure(mode, fit, total, sizes)", "+allocate(pid, size, owner): Partition",
         "+free(pid): boolean", "+internalFragmentation(): int",
         "+externalFragmentation(): int", "+largestFree(): int"], (1, 3)),
    ("FileManager", "", [
        "-fsType: String", "-blockSize: int", "-totalBlocks: int",
        "-nodes: Map<int,FileNode>", "-blockOwner: int[]"],
        ["+format(type, blockSize, totalBlocks, tick)", "+create(path, dir, owner, perms, tick)",
         "+read(path)", "+write(path, data, tick)", "+rename(path, name, tick)",
         "+delete(path, tick)", "+chmod(path, perms, tick)", "+fragmentedFiles(): int"], (2, 3)),
    ("DeviceDriver", "abstract", [
        "-name: String", "-irq: int", "-kbPerTick: int"],
        ["+name(): String", "+irq(): int", "+kbPerTick(): int",
         "+description(): String"], (3, 3)),
    ("SecurityController", "", [
        "-users: Map<String,User>", "-store: Store"],
        ["+authenticate(u, p): User", "+check(u, res, op, owner, perms): Decision",
         "+create(username, password, role)", "+userList()", "+matrix()"], (4, 3)),

    ("BankerAlgorithm", "", [
        "-total: int[]", "-available: int[]", "-max: Map<int,int[]>",
        "-allocation: Map<int,int[]>"],
        ["+configure(resources)", "+register(pid, max)", "+need(pid): int[]",
         "+request(pid, req[])", "+release(pid)", "+safeSequence(): List<int>"],
        (0, 4)),
    ("Partition", "", [
        "+start: int", "+size: int", "+pid: int", "+requested: int",
        "+owner: String"],
        ["+isFree(): boolean"], (1, 4)),
    ("FileNode", "", [
        "+id: int", "+parentId: int", "+name: String", "+dir: boolean",
        "+size: int", "+created: long", "+modified: long", "+owner: String",
        "+perms: String", "+blocks: List<int>", "+indirect: int"], [], (2, 4)),
    ("DMAController", "", [
        "-current: Transfer", "-queue: Deque<Transfer>", "-completed: long",
        "-transferredKb: long"],
        ["+enqueue(pid, device, addr, size, kbPerTick)", "+tick(): Transfer",
         "+cancel(pid)"], (3, 4)),
    ("User", "", ["+username: String", "+salt: String", "+hash: String",
                  "+role: Role"], [], (4, 4)),

    ("Semaphore", "", ["+name: String", "+value: int", "+waiting: Deque<PCB>"],
        [], (0, 5)),
    ("DiskScheduler", "", [],
        ["+schedule(alg, reqs, head, cylinders, up): Result"], (1, 5)),
    ("Socket", "", ["+pid: int", "+port: int", "+in: Deque<String>",
                    "+out: Deque<String[]>", "+sent: long", "+received: long",
                    "+dropped: long"], ["+toMap()"], (2, 5)),
    ("DiskDriver", "", [], [], (3, 5)),
    ("NetworkDriver", "", [], [], (4, 5)),
    ("Store", "interface", [],
        ["+loadUsers()", "+saveUser(u)", "+appendAudit(e)", "+loadAudit(limit)",
         "+loadDisk()", "+saveDisk(d)", "+loadFsConfig()", "+loadFsNodes()",
         "+saveFs(config, nodes)", "+clear()"], (1, 6)),
    ("JdbcPersistence", "", ["-conn: Connection"],
        ["+forSession(sessionId): Store", "+close()"], (2, 6)),
    ("Api", "", ["-sessions: Map<String,Kernel>", "-persistence: Persistence"],
        ["+handle(method, path, body, session): Result"], (3, 6)),
]

# ----------------------------------------------------------------------------
# REQUERIMIENTOS FUNCIONALES
# (id, módulo, nombre, entrada, procesamiento, salida, restricciones, [CU])
# ----------------------------------------------------------------------------
MODULOS = ["Procesos", "Memoria", "Archivos", "E/S", "Seguridad", "Núcleo"]
MOD_TITULO = {
    "Procesos": "Administración de Procesos",
    "Memoria": "Administración de Memoria",
    "Archivos": "Administración de Archivos",
    "E/S": "Administración de Entrada/Salida",
    "Seguridad": "Administración de Seguridad",
    "Núcleo": "Microkernel y servicios transversales",
}

RF = [
    ("RF-01", "Procesos", "Gestión de aplicaciones y procesos",
     "Nombre de la aplicación, lista de ráfagas (CPU/E-S) y prioridad",
     "Registra la aplicación, crea el proceso con PID único y su PCB en estado Nuevo",
     "Proceso visible en la tabla de procesos",
     "Máx. 20 procesos simultáneos; la creación la realiza el ProcessServer",
     ["CU-01"]),
    ("RF-02", "Procesos", "Planificación Round Robin",
     "Quantum en ticks (configurable)",
     "Asigna la CPU por turnos; al agotarse el quantum expropia y reencola",
     "Diagrama de ejecución y métricas de espera y retorno",
     "Quantum ≥ 1 tick", ["CU-02"]),
    ("RF-03", "Procesos", "Prioridades apropiativas",
     "Prioridad de cada PCB",
     "Expropia al proceso en CPU cuando llega uno de mayor prioridad",
     "Orden de ejecución y métricas",
     "Prioridad 0–9; el número menor es la mayor prioridad", ["CU-02"]),
    ("RF-04", "Procesos", "Planificación SJF/SRTF",
     "Ráfaga restante de cada proceso",
     "Elige el menor tiempo restante; SRTF expropia al llegar uno más corto",
     "Orden de ejecución y métricas",
     "Las ráfagas se conocen al crear el proceso", ["CU-02"]),
    ("RF-05", "Procesos", "Visualización del PCB",
     "Proceso seleccionado",
     "Muestra PID, estado, registros PC, SP y Acc, prioridad, tiempo de CPU y punteros a memoria",
     "Panel del PCB actualizado en cada tick",
     "Estados: Nuevo, Listo, Ejecución, Bloqueado y Terminado",
     ["CU-01", "CU-02"]),
    ("RF-06", "Procesos", "Colas de procesos en tiempo real",
     "Eventos de transición de estado",
     "Mueve el PCB entre la cola de listos, la CPU y las colas de espera de E/S o eventos",
     "Vista gráfica de las colas",
     "Refresco de la interfaz ≤ 100 ms", ["CU-02"]),
    ("RF-07", "Procesos", "IPC por mensajes y semáforos",
     "Instrucciones SEND, RECV, WAIT y SIGNAL de los procesos",
     "Entrega mensajes o aplica wait/signal; bloquea o despierta procesos",
     "Estado de buzones y semáforos",
     "Toda comunicación pasa por el Kernel", ["CU-03"]),
    ("RF-08", "Procesos", "Algoritmo del Banquero",
     "Available, Max, Allocation y solicitud (Request)",
     "Calcula Need = Max − Allocation y ejecuta la prueba de estado seguro",
     "Matrices Allocation, Max y Need; secuencia segura; solicitud concedida o rechazada",
     "Hasta 5 tipos de recurso y 10 procesos", ["CU-04"]),
    ("RF-09", "Procesos", "Cambio de contexto con overhead",
     "Ticks de overhead (configurable)",
     "Guarda y restaura el PCB consumiendo ticks sin trabajo útil",
     "Contadores de conmutaciones y de ticks de overhead",
     "Overhead ≥ 0 ticks", ["CU-02"]),

    ("RF-10", "Memoria", "Memoria estática (particiones fijas)",
     "Número y tamaño de las particiones",
     "Asigna un proceso por partición y calcula el espacio desperdiciado",
     "Mapa de particiones",
     "Se configura antes de iniciar la simulación", ["CU-05"]),
    ("RF-11", "Memoria", "Memoria dinámica (particiones variables)",
     "Algoritmo (First, Best o Worst-Fit) y tamaño solicitado",
     "Busca un hueco, lo divide y asigna; al liberar fusiona huecos contiguos",
     "Mapa de memoria actualizado",
     "Memoria total configurable (1024 KB por defecto)", ["CU-05", "CU-06"]),
    ("RF-12", "Memoria", "Análisis de fragmentación",
     "Estado actual de la memoria",
     "Calcula la fragmentación interna y la externa tras cada asignación o liberación",
     "Valores en KB y % y mapa con colores",
     "Se recalcula después de cada operación", ["CU-06"]),
    ("RF-13", "Memoria", "Servidor de Memoria por mensajes",
     "Solicitudes de asignación y liberación de los procesos",
     "El Kernel enruta el IPCMessage al MemoryServer, que responde",
     "Respuesta de éxito o error",
     "Ningún módulo invoca a MemoryManager directamente", ["CU-05", "CU-06"]),

    ("RF-14", "Archivos", "Sistema de archivos jerárquico",
     "Estructura de directorios y archivos",
     "Mantiene el árbol con tamaño, fecha de creación, propietario y permisos rwx",
     "Vista en árbol con metadatos",
     "Nombre único dentro de cada directorio", ["CU-07"]),
    ("RF-15", "Archivos", "Formateo FAT o inodos",
     "Tipo de FS y tamaño de bloque o clúster",
     "Construye la tabla FAT o de inodos y el directorio raíz",
     "Estadísticas del FS formateado",
     "Solo Root; el formateo borra los datos", ["CU-08"]),
    ("RF-16", "Archivos", "Operaciones CRUD",
     "Operación (crear, leer, modificar, renombrar o eliminar) y ruta",
     "Ejecuta la operación y actualiza metadatos y tabla de asignación",
     "Árbol y tabla de asignación actualizados",
     "Requiere el permiso rwx correspondiente", ["CU-07"]),

    ("RF-17", "E/S", "Parametrización de discos",
     "Cilindros, pistas, sectores, rpm y tipo (magnético o SSD)",
     "Valida y guarda la geometría del disco",
     "Disco configurado",
     "Todos los valores > 0", ["CU-09"]),
    ("RF-18", "E/S", "Planificación del brazo de disco",
     "Cola de cilindros y posición inicial del brazo",
     "Ordena las solicitudes con FCFS, SSTF, SCAN o C-SCAN",
     "Orden de atención y cilindros recorridos",
     "Cilindros dentro del rango del disco", ["CU-09"]),
    ("RF-19", "E/S", "Interrupciones y DMA",
     "Operación de E/S de bloque de un proceso",
     "El DMA copia entre el dispositivo y la RAM sin la CPU y al final levanta una interrupción",
     "Bitácora de interrupciones y estado del canal DMA",
     "La CPU no participa en la copia", ["CU-10"]),
    ("RF-20", "E/S", "Interfaz de red simulada",
     "Paquete, socket de origen y de destino",
     "Encola el paquete en el buffer de salida y lo entrega al buffer de entrada del destino",
     "Paquetes recibidos y contadores",
     "Buffers de tamaño finito", ["CU-11"]),

    ("RF-21", "Seguridad", "Autenticación y perfiles",
     "Usuario y contraseña, o acceso como Invitado",
     "Valida las credenciales y crea la sesión",
     "Sesión con rol Root, Estándar o Invitado",
     "Contraseñas almacenadas como hash", ["CU-12"]),
    ("RF-22", "Seguridad", "Control de acceso (ACL)",
     "Usuario, recurso y operación",
     "Consulta la matriz ACL para ejecución de procesos, memoria y archivos",
     "Decisión de permitir o denegar",
     "Toda operación pasa por el SecurityServer",
     ["CU-01", "CU-07", "CU-08", "CU-13"]),
    ("RF-23", "Seguridad", "Auditoría de seguridad",
     "Eventos de seguridad",
     "Registra accesos no autorizados, violaciones de memoria y escalamientos de privilegios fallidos",
     "Tabla de eventos filtrable",
     "Solo Root la consulta; el log no se edita",
     ["CU-10", "CU-12", "CU-13", "CU-14"]),

    ("RF-24", "Núcleo", "Servicios mínimos del microkernel",
     "IPCMessage, interrupciones y ticks de reloj",
     "El Kernel solo planifica, enruta mensajes y despacha interrupciones; lo demás vive en servidores",
     "Mensajes entregados a cada servidor",
     "Los servidores no se invocan entre sí directamente",
     ["CU-01", "CU-03", "CU-05"]),
    ("RF-25", "Núcleo", "Reloj de simulación y consola de logs",
     "Controles iniciar, pausar, paso a paso y velocidad",
     "Avanza los ticks y registra los eventos en la consola",
     "Consola de logs",
     "Velocidad configurable", ["CU-02", "CU-03"]),
    ("RF-26", "Núcleo", "Persistencia local",
     "Usuarios, logs, configuración de discos y sistema de archivos",
     "Guarda y restaura el estado en una base de datos relacional (H2) mediante JDBC",
     "Estado conservado al recargar la página o reiniciar el servidor",
     "Base H2 local en archivo; sin servicios externos; un esquema por sesión",
     ["CU-08", "CU-09", "CU-12", "CU-14"]),
]

# ----------------------------------------------------------------------------
# REQUERIMIENTOS NO FUNCIONALES  (id, atributo, descripción, verificación)
# ----------------------------------------------------------------------------
RNF = [
    ("RNF-01", "Arquitectura microkernel",
     "El núcleo solo ofrece planificación básica, IPC e interrupciones; los cinco servidores se ejecutan aislados y se comunican únicamente con IPCMessage.",
     "Revisión de dependencias: ningún paquete de servidor importa a otro ni se inyecta como bean en otro."),
    ("RNF-02", "Plataforma web",
     "Backend en Java 17 con Spring Boot 3 que expone una API REST y sirve el cliente web (HTML, CSS y JavaScript sin dependencias); la interfaz avanza la simulación por sondeo (POST /api/tick).",
     "El servidor arranca con un solo comando (mvn spring-boot:run) y la interfaz funciona en Chrome, Edge y Firefox recientes."),
    ("RNF-03", "Rendimiento",
     "La simulación avanza al menos 10 ticks por segundo y cada petición de tick devuelve el estado a la interfaz en ≤ 100 ms (sin contar la red) con 20 procesos.",
     "Medición en la demostración con 20 procesos."),
    ("RNF-04", "Reproducibilidad",
     "La simulación es determinista (sin números aleatorios): la misma configuración y las mismas acciones producen la misma traza de ejecución.",
     "Dos ejecuciones con la misma carga generan el mismo diagrama de Gantt."),
    ("RNF-05", "Usabilidad",
     "Los parámetros se editan en formularios con validación en el servidor y mensajes de error claros (el inicio de sesión usa un modal), sin escribir código.",
     "Cada parámetro de los RF se puede cambiar desde la interfaz."),
    ("RNF-06", "Persistencia",
     "Los datos de RF-26 sobreviven a recargar la página y a reiniciar el servidor, y existe una opción para restablecer la base.",
     "Reiniciar el servidor y comprobar usuarios, logs, discos y FS."),
    ("RNF-07", "Seguridad de la simulación",
     "Los programas simulados son listas de instrucciones del propio simulador; no se ejecuta código arbitrario (sin ScriptEngine ni reflexión dinámica).",
     "Revisión del código: no se usa ScriptEngine, reflexión dinámica ni Runtime.exec."),
    ("RNF-08", "Mantenibilidad",
     "Un paquete Java por servidor (process, memory, file, io, security), con la interfaz de mensajes documentada en la tabla de tipos de IPCMessage.",
     "Cada tipo de mensaje tiene un único servidor receptor."),
    ("RNF-09", "Coherencia y trazabilidad",
     "Nombres de clases, métodos y tipos de mensaje idénticos en informe, diagramas y código; cada RF tiene al menos un CU.",
     "Matriz de trazabilidad y revisión cruzada antes de cada entrega."),
    ("RNF-10", "Aislamiento por sesión",
     "Cada sesión del navegador tiene su propia instancia del Kernel y de los servidores; dos usuarios no comparten ticks ni procesos.",
     "Abrir dos pestañas y comprobar que la simulación es independiente."),
]

# ----------------------------------------------------------------------------
# TIPOS DE MENSAJE IPC (tipo, emisor→receptor, propósito)
# ----------------------------------------------------------------------------
MENSAJES = [
    ("PROC_CREATE / PROC_KILL / PROC_EXIT", "UI → ProcessServer", "Crear, matar o terminar un proceso"),
    ("PROC_BLOCK / PROC_WAKE / PROC_IO", "UI o proceso → ProcessServer", "Bloquear, despertar o pedir E/S simple"),
    ("PROC_STATE", "UI → ProcessServer", "Consultar PCB, colas, buzones, semáforos y Banquero"),
    ("IPC_SEND / IPC_RECV", "Proceso → ProcessServer", "Enviar o recibir un mensaje entre procesos"),
    ("SEM_CREATE / SEM_WAIT / SEM_SIGNAL", "Proceso → ProcessServer", "Crear y operar semáforos"),
    ("BANKER_CONFIG / BANKER_REGISTER / BANKER_REQUEST / BANKER_RELEASE", "UI → ProcessServer", "Algoritmo del Banquero"),
    ("PROC_DMA / PROC_NET_BIND / PROC_NET_SEND / PROC_NET_RECV", "UI → ProcessServer", "E/S de un proceso (valida y reenvía al IOServer)"),
    ("MEM_ALLOC / MEM_FREE", "ProcessServer → MemoryServer", "Asignar o liberar memoria"),
    ("MEM_ACCESS", "UI → MemoryServer", "Acceder a una dirección y validar base y límite"),
    ("MEM_CONFIG / MEM_STATE", "UI → MemoryServer", "Configurar el esquema y consultar el mapa"),
    ("FS_CREATE / FS_READ / FS_WRITE / FS_RENAME / FS_DELETE / FS_CHMOD", "UI → FileServer", "Operaciones CRUD y permisos"),
    ("FS_FORMAT / FS_STATE", "UI → FileServer", "Formatear (FAT o inodos) y consultar la tabla de asignación"),
    ("IO_CONFIG / IO_DISK", "UI → IOServer", "Parametrizar el disco y planificar el brazo"),
    ("IO_DMA", "ProcessServer → IOServer", "Programar una transferencia DMA"),
    ("NET_BIND / NET_SEND / NET_RECV", "ProcessServer → IOServer", "Abrir, enviar o recibir por socket"),
    ("IO_CLOSE / IO_STATE", "ProcessServer o UI → IOServer", "Cerrar los recursos de un proceso y consultar el estado"),
    ("IRQ", "IOServer → Kernel", "Interrupción de fin de transferencia o de paquete"),
    ("IO_DONE", "Kernel → ProcessServer", "Desbloquear al proceso tras la interrupción"),
    ("SCHED_CONFIG / SCHED_ENQUEUE / SCHED_REMOVE", "UI o ProcessServer → Kernel", "Configurar y alimentar el planificador"),
    ("SEC_LOGIN / SEC_LOGOUT / SEC_SU", "UI → SecurityServer", "Autenticar, cerrar sesión y escalar a root"),
    ("SEC_CHECK", "Cualquier servidor → SecurityServer", "Consultar la ACL y los permisos rwx"),
    ("SEC_AUDIT / SEC_AUDIT_QUERY", "Servidores o UI → SecurityServer", "Registrar o consultar eventos de auditoría"),
    ("SEC_USER_CREATE / SEC_STATE / SEC_RESET", "UI → SecurityServer", "Administrar usuarios, ver la matriz ACL y restablecer la base"),
]

# ----------------------------------------------------------------------------
# CASOS DE USO
# id, nombre, módulo, actor, precondición, pasos[], decisiones{paso:(cond, alt)},
# postcondición, operaciones["Clase.método"]
# ----------------------------------------------------------------------------
CU = [
    dict(id="CU-01", nombre="Crear aplicación y proceso", modulo="Procesos",
         actor="Usuario",
         pre="Sesión iniciada con permiso de ejecución",
         pasos=["El usuario define la aplicación: nombre, ráfagas y prioridad",
                "La interfaz envía PROC_CREATE al ProcessServer",
                "El SecurityServer verifica el permiso de ejecución",
                "El ProcessServer crea el PCB y pide memoria al MemoryServer",
                "El PCB pasa a Listo y entra en la cola de listos"],
         dec={3: ("¿Permiso de ejecución concedido?",
                  "Registrar el intento y rechazar"),
              4: ("¿Memoria asignada?",
                  "Pasar a Terminado e informar el error")},
         post="PCB visible en la tabla de procesos en estado Listo",
         ops=["ProcessServer.create", "SecurityController.check", "MemoryManager.allocate", "Kernel.route"]),
    dict(id="CU-02", nombre="Planificar la CPU y conmutar contexto",
         modulo="Procesos", actor="Usuario, Kernel",
         pre="Existe al menos un proceso creado",
         pasos=["El usuario elige algoritmo (RR, prioridades o SRTF), quantum y overhead",
                "En cada tick el Scheduler revisa la cola de listos",
                "El Scheduler decide si debe expropiar al proceso actual",
                "Se guarda el PCB saliente y se restaura el entrante, consumiendo ticks de overhead",
                "La interfaz actualiza la CPU y las colas"],
         dec={2: ("¿Hay procesos listos?", "CPU ociosa durante el tick"),
              3: ("¿Debe cambiar el proceso?",
                  "Continuar con el proceso actual")},
         post="Un PCB en Ejecución y colas actualizadas",
         ops=["Kernel.tick", "Scheduler.selectNext", "Scheduler.step", "Scheduler.dispatch", "PCB.saveContext", "PCB.restoreContext"]),
    dict(id="CU-03", nombre="Comunicar procesos mediante IPC",
         modulo="Procesos", actor="Proceso simulado",
         pre="Dos o más procesos creados",
         pasos=["Un proceso ejecuta SEND, RECV, WAIT o SIGNAL",
                "El ProcessServer construye el IPCMessage y lo entrega al Kernel",
                "El Kernel enruta el mensaje al destinatario o al semáforo",
                "Se aplica la operación (entrega o wait/signal)",
                "Se actualizan los PCB y la consola de logs"],
         dec={3: ("¿Existe el destinatario?",
                  "Descartar el mensaje y registrar el error"),
              4: ("¿El proceso debe bloquearse?",
                  "Pasar a Bloqueado en la cola del semáforo o buzón")},
         post="Mensaje entregado o proceso bloqueado, con log registrado",
         ops=["ProcessServer.ipcSend", "ProcessServer.ipcRecv", "Kernel.send", "Kernel.route", "ProcessServer.semWait", "ProcessServer.semSignal", "ProcessServer.block", "ProcessServer.makeReady"]),
    dict(id="CU-04", nombre="Verificar estado seguro (Banquero)",
         modulo="Procesos", actor="Usuario",
         pre="Recursos y procesos configurados",
         pasos=["El usuario define Available, Max y Allocation",
                "El sistema calcula la matriz Need = Max − Allocation",
                "Un proceso hace una solicitud (Request)",
                "El BankerAlgorithm simula la asignación y prueba la seguridad",
                "La interfaz muestra las matrices y la secuencia segura"],
         dec={3: ("¿Request ≤ Need y ≤ Available?",
                  "Rechazar o hacer esperar la solicitud"),
              4: ("¿El estado resultante es seguro?",
                  "Revertir la simulación y bloquear al proceso")},
         post="Solicitud concedida o rechazada con matrices visibles",
         ops=["BankerAlgorithm.need", "BankerAlgorithm.request", "BankerAlgorithm.safeSequence", "ProcessServer.block"]),
    dict(id="CU-05", nombre="Asignar memoria", modulo="Memoria",
         actor="Proceso, Usuario",
         pre="Esquema de memoria configurado",
         pasos=["El usuario configura el esquema (estático o dinámico) y el algoritmo",
                "Un proceso solicita N KB con MEM_ALLOC al MemoryServer",
                "El MemoryManager busca partición o hueco según el algoritmo",
                "Se asigna y se actualiza el mapa y los punteros del PCB",
                "El MemoryServer responde la confirmación por IPC"],
         dec={2: ("¿Tamaño válido (> 0 y ≤ total)?",
                  "Rechazar la solicitud"),
              3: ("¿Hay partición o hueco suficiente?",
                  "Responder error; el proceso espera")},
         post="Memoria asignada y mapa actualizado",
         ops=["MemoryServer.requestAlloc", "MemoryManager.allocate", "Partition.isFree", "Kernel.route"]),
    dict(id="CU-06", nombre="Liberar memoria y analizar fragmentación",
         modulo="Memoria", actor="Proceso, Usuario",
         pre="El proceso tiene memoria asignada",
         pasos=["Un proceso termina y se envía MEM_FREE al MemoryServer",
                "El MemoryManager libera la partición y fusiona huecos contiguos",
                "Se calcula la fragmentación interna y la externa",
                "Se redibuja el mapa con los indicadores"],
         dec={1: ("¿El proceso posee memoria?",
                  "Ignorar y registrar una advertencia")},
         post="Mapa y fragmentación actualizados",
         ops=["MemoryServer.requestFree", "MemoryManager.free", "MemoryManager.internalFragmentation", "MemoryManager.externalFragmentation"]),
    dict(id="CU-07", nombre="Gestionar archivos y directorios (CRUD)",
         modulo="Archivos", actor="Usuario",
         pre="Sistema de archivos formateado y sesión activa",
         pasos=["El usuario elige la operación y la ruta",
                "El FileServer consulta permisos al SecurityServer",
                "El FileManager ejecuta la operación sobre el árbol y la tabla",
                "Se actualizan metadatos y bloques asignados",
                "La interfaz refresca el árbol y la tabla de asignación"],
         dec={2: ("¿Permiso rwx concedido?",
                  "Denegar y registrar en auditoría"),
              3: ("¿Ruta válida y espacio suficiente?",
                  "Informar el error sin modificar el FS")},
         post="FS actualizado con metadatos coherentes",
         ops=["FileServer.handle", "FileManager.create", "FileManager.read", "FileManager.write", "FileManager.rename", "FileManager.delete", "SecurityController.check"]),
    dict(id="CU-08", nombre="Formatear el sistema de archivos",
         modulo="Archivos", actor="Usuario Root",
         pre="Sesión iniciada",
         pasos=["El usuario elige el tipo (FAT o inodos) y el tamaño de bloque",
                "La interfaz pide confirmar, porque se borrarán los datos",
                "El FileManager calcula los bloques y crea la tabla y la raíz",
                "La nueva estructura se guarda en la base de datos"],
         dec={1: ("¿El usuario tiene rol Root?",
                  "Denegar y registrar el intento de escalamiento"),
              2: ("¿Confirma el formateo?", "Cancelar sin cambios")},
         post="FS vacío con la tabla de asignación creada",
         ops=["FileManager.format", "SecurityController.check", "SecurityServer.record"]),
    dict(id="CU-09", nombre="Planificar el brazo de disco", modulo="E/S",
         actor="Usuario",
         pre="Disco parametrizado",
         pasos=["El usuario fija cilindros, pistas, sectores y rpm y se guarda la configuración",
                "El usuario carga la cola de cilindros y la posición inicial",
                "El usuario elige FCFS, SSTF, SCAN o C-SCAN",
                "El DeviceDriver calcula el orden y el movimiento del brazo",
                "La interfaz anima el brazo y muestra las métricas"],
         dec={2: ("¿Cilindros dentro del rango?",
                  "Rechazar las solicitudes inválidas")},
         post="Orden de atención y cilindros recorridos",
         ops=["IOServer.disk", "DiskScheduler.schedule"]),
    dict(id="CU-10", nombre="Transferir datos por DMA con interrupción",
         modulo="E/S", actor="Proceso simulado",
         pre="Proceso en ejecución y dispositivo disponible",
         pasos=["El proceso pide una E/S de bloque y pasa a Bloqueado",
                "El IOServer programa el DMAController (dispositivo, dirección y cantidad)",
                "El DMAController copia los datos sin usar la CPU",
                "Al terminar levanta una interrupción",
                "El InterruptController despacha y el proceso pasa a Listo"],
         dec={2: ("¿La región pertenece al proceso?",
                  "Auditar la violación de memoria y abortar"),
              3: ("¿La transferencia falla?",
                  "Levantar una interrupción de error")},
         post="Datos en RAM y proceso en Listo",
         ops=["IOServer.dmaRequest", "DMAController.enqueue", "DMAController.tick", "InterruptController.raise", "InterruptController.dispatch", "ProcessServer.block", "ProcessServer.makeReady", "SecurityServer.record"]),
    dict(id="CU-11", nombre="Enviar y recibir paquetes (socket simulado)",
         modulo="E/S", actor="Proceso simulado",
         pre="Dos procesos con sockets abiertos",
         pasos=["El proceso emisor escribe datos en su socket",
                "El IOServer coloca el paquete en el buffer de salida",
                "La interfaz de red lo entrega al buffer de entrada del destino",
                "El proceso receptor lee y se actualizan los contadores"],
         dec={2: ("¿Hay espacio en el buffer de salida?",
                  "Bloquear al emisor hasta que haya espacio"),
              3: ("¿Existe el socket destino?",
                  "Descartar el paquete y registrar")},
         post="Paquete recibido y contadores actualizados",
         ops=["IOServer.netSend", "IOServer.netRecv"]),
    dict(id="CU-12", nombre="Autenticar usuario", modulo="Seguridad",
         actor="Usuario",
         pre="Existen usuarios registrados",
         pasos=["El usuario ingresa credenciales o elige Invitado",
                "La interfaz envía SEC_LOGIN al SecurityServer",
                "El SecurityController compara con el hash guardado en la base de datos",
                "Se crea la sesión con su rol y se habilitan los paneles",
                "Se registra el inicio de sesión en la auditoría"],
         dec={3: ("¿Credenciales válidas?",
                  "Registrar el intento fallido y mostrar el error")},
         post="Sesión activa con rol Root, Estándar o Invitado",
         ops=["SecurityServer.login", "SecurityController.authenticate", "SecurityServer.record"]),
    dict(id="CU-13", nombre="Verificar permisos (ACL)", modulo="Seguridad",
         actor="Servidores",
         pre="Sesión activa",
         pasos=["Un servidor recibe una solicitud (ejecutar, memoria o archivo)",
                "Envía SEC_CHECK con usuario, recurso y operación",
                "El SecurityController busca la entrada en la ACL",
                "Devuelve permitir o denegar al servidor",
                "El servidor continúa o rechaza la operación"],
         dec={3: ("¿La ACL permite la operación?",
                  "Denegar y auditar acceso no autorizado")},
         post="Operación autorizada o rechazada con evidencia en el log",
         ops=["SecurityServer.check", "SecurityController.check", "SecurityServer.record"]),
    dict(id="CU-14", nombre="Consultar la auditoría de seguridad",
         modulo="Seguridad", actor="Usuario Root",
         pre="Eventos registrados",
         pasos=["El usuario abre la consola de auditoría",
                "El SecurityServer recupera los eventos guardados",
                "El usuario aplica filtros (tipo, usuario, rango de ticks)",
                "La interfaz muestra la tabla de eventos"],
         dec={1: ("¿El usuario tiene rol Root?",
                  "Denegar y registrar el intento")},
         post="Eventos filtrados visibles",
         ops=["SecurityServer.query"]),
]


# ----------------------------------------------------------------------------
# ACTORES, INCLUSIONES Y RELACIÓN RNF -> RF
# ----------------------------------------------------------------------------
ACTORES = {
    "CU-01": ["Usuario"], "CU-02": ["Usuario", "Kernel"],
    "CU-03": ["Proceso simulado"], "CU-04": ["Usuario"],
    "CU-05": ["Usuario", "Proceso simulado"], "CU-06": ["Usuario", "Proceso simulado"],
    "CU-07": ["Usuario"], "CU-08": ["Usuario Root"], "CU-09": ["Usuario"],
    "CU-10": ["Proceso simulado"], "CU-11": ["Proceso simulado"],
    "CU-12": ["Usuario"], "CU-13": ["Servidor"], "CU-14": ["Usuario Root"],
}
for _c in CU:
    _c["actor"] = ", ".join(ACTORES[_c["id"]])

INCLUDES = [("CU-01", "CU-05"), ("CU-01", "CU-13"), ("CU-07", "CU-13"),
            ("CU-08", "CU-13")]

RNF_RF = {
    "RNF-01": ["RF-07", "RF-13", "RF-24"],
    "RNF-02": ["RF-25", "RF-26"],
    "RNF-03": ["RF-02", "RF-03", "RF-04", "RF-06", "RF-25"],
    "RNF-04": ["RF-02", "RF-03", "RF-04", "RF-18", "RF-25"],
    "RNF-05": ["RF-01", "RF-02", "RF-10", "RF-11", "RF-15", "RF-17", "RF-21"],
    "RNF-06": ["RF-15", "RF-17", "RF-21", "RF-23", "RF-26"],
    "RNF-07": ["RF-01", "RF-22"],
    "RNF-08": ["RF-13", "RF-24"],
    "RNF-09": [],   # transversal: aplica a todos los requerimientos
    "RNF-10": ["RF-24", "RF-25"],
}


# ----------------------------------------------------------------------------
# VALIDACIÓN CRUZADA
# ----------------------------------------------------------------------------
def validar():
    errores = []
    nombres = {c[0] for c in CLASES}
    metodos = {}
    for n, _, attrs, mets, _ in CLASES:
        metodos[n] = {m.split("(")[0].lstrip("+-#") for m in mets}
    cu_ids = {c["id"] for c in CU}
    rf_ids = [r[0] for r in RF]
    if len(set(rf_ids)) != len(rf_ids):
        errores.append("RF duplicados")
    cus_usados = set()
    for r in RF:
        if r[1] not in MODULOS:
            errores.append(f"{r[0]}: módulo inválido")
        if not r[7]:
            errores.append(f"{r[0]}: sin caso de uso")
        for c in r[7]:
            cus_usados.add(c)
            if c not in cu_ids:
                errores.append(f"{r[0]}: CU inexistente {c}")
    for c in cu_ids - cus_usados:
        errores.append(f"{c}: ningún RF lo referencia")
    for c in CU:
        if not (4 <= len(c["pasos"]) <= 5):
            errores.append(f"{c['id']}: pasos fuera de rango")
        for p in c["dec"]:
            if not (1 <= p <= len(c["pasos"])):
                errores.append(f"{c['id']}: decisión tras paso inexistente")
        for op in c["ops"]:
            cl, m = op.split(".")
            if cl not in nombres:
                errores.append(f"{c['id']}: clase inexistente {cl}")
            elif m not in metodos[cl]:
                errores.append(f"{c['id']}: método inexistente {op}")
    ids_rf = set(rf_ids)
    ids_rnf = {r[0] for r in RNF}
    for k, v in RNF_RF.items():
        if k not in ids_rnf:
            errores.append(f"RNF inexistente {k}")
        for r in v:
            if r not in ids_rf:
                errores.append(f"{k}: RF inexistente {r}")
    for k in ids_rnf - set(RNF_RF):
        errores.append(f"{k}: sin entrada en RNF_RF")
    ops_cu = {c["id"]: set(c["ops"]) for c in CU}
    for a, b in INCLUDES:
        if not (ops_cu[a] & ops_cu[b]):
            errores.append(f"include {a}->{b} sin operación compartida")
    for c in CU:
        if not ACTORES.get(c["id"]):
            errores.append(f"{c['id']}: sin actor")
    # toda clase con métodos debe ser usada por algún CU (salvo base/estructura)
    usadas = {op.split(".")[0] for c in CU for op in c["ops"]}
    sin_uso = [n for n in nombres if n not in usadas]
    return errores, sin_uso, metodos


if __name__ == "__main__":
    e, s, m = validar()
    print("errores:", e)
    print("clases sin CU:", s)
    print(len(RF), "RF,", len(RNF), "RNF,", len(CU), "CU,", len(CLASES), "clases,",
          sum(len(v) for v in m.values()), "métodos")
