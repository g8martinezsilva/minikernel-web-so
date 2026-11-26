# minikernel-web-so

Simulador web de un **minikernel con arquitectura de microkernel**, desarrollado para la asignatura Sistemas Operativos (Grupo 82) de la Universidad Distrital Francisco José de Caldas.

## Integrantes

| Nombre | Código |
|---|---|
| Gabriela Martínez Silva | 20231020205 |
| Carol Stefanya Velasco Rodríguez | 20231020215 |
| Kaleth Molina Díaz | 20232020096 |
| Camilo Andrés Gamez Camino | 20231020193 |

Docente: Gerald Breek Fuenmayor Rivadeneira

## Arquitectura

El núcleo (`Kernel`) solo ofrece planificación básica de CPU, enrutamiento de mensajes IPC e interrupciones. Los servicios viven en cinco servidores en espacio de usuario que se comunican únicamente mediante `IPCMessage`:

- `ProcessServer`: procesos, PCB, planificación, IPC, semáforos y algoritmo del Banquero.
- `MemoryServer`: particiones fijas y variables (First, Best y Worst-Fit) y fragmentación.
- `FileServer`: sistema de archivos jerárquico (FAT o inodos) y operaciones CRUD.
- `IOServer`: disco (FCFS, SSTF, SCAN, C-SCAN), interrupciones, DMA y red simulada.
- `SecurityServer`: usuarios, roles, ACL y auditoría.

Capas: cliente web, API Spring Boot (WebSocket y REST), servidores, microkernel y hardware simulado.

## Tecnologías previstas

- Java 17 y Spring Boot 3
- WebSocket (STOMP) y REST
- Spring Data JPA con H2 (desarrollo) o PostgreSQL
- Thymeleaf y JavaScript para el cliente web

## Estructura del repositorio

```
backend/    Servidor Spring Boot: paquetes kernel, process, memory y web
frontend/   Cliente web
docs/       Documentación y diagramas
  avance1/  Informe del Avance 1 (LaTeX, PDF y figuras)
  avance2/  Informe del Avance 2 (LaTeX, PDF, figuras y diagramas de secuencia)
```

## Documentación

- Informe del Avance 1: `docs/avance1/Avance1_Minikernel.pdf` (fuente en `Avance1_Minikernel.tex`; las figuras están en `docs/avance1/figuras/`).
- Diagramas editables: `docs/Avance1_Diagramas.drawio` y código PlantUML en `docs/Avance1_Diagramas_todos.puml`.

## Estado

| Entrega | Contenido | Estado |
|---|---|---|
| Avance 1 | Requerimientos, casos de uso, diagramas de actividad y de clases | Entregado |
| Avance 2 | Prototipo web de Procesos y Memoria | Implementado (ver abajo) |
| Entrega final | Archivos, E/S, Seguridad, persistencia y pruebas | Pendiente |

## Cómo ejecutar

Requisitos: JDK 17 o superior (y Maven 3.9+ para la versión Spring Boot).

**Con Maven (Spring Boot)**

```
cd backend
mvn spring-boot:run
```

Abrir http://localhost:8080. Maven empaqueta `frontend/` como contenido estático.

**Solo con el JDK (sin Maven), en PowerShell**

```
cd backend
$src = Get-ChildItem -Recurse src\main\java -Filter *.java | Where-Object { $_.Name -notin 'MinikernelApplication.java','ApiController.java' } | ForEach-Object FullName
javac -encoding UTF-8 -d out $src
java -cp out edu.udistrital.minikernel.dev.DevServer 8080 ..\frontend
```

**Verificaciones y experimentos del Avance 2** (sin dependencias; agregue los `.java` de `src\test\java` a la compilación)

```
java -cp out edu.udistrital.minikernel.SelfCheck     # 45 verificaciones
java -cp out edu.udistrital.minikernel.Experiment    # datos de las tablas del informe
```

## Alcance del Avance 2

- Procesos: PCB (PID, estado, PC, SP, ACC, prioridad, CPU, punteros a memoria), colas de listos/CPU/bloqueados, Round Robin (quantum), Prioridades apropiativas, SJF y SRTF, overhead de cambio de contexto en ticks, IPC por mensajes, semáforos y algoritmo del Banquero (Allocation, Max, Need).
- Memoria: particiones fijas y variables con First/Best/Worst-Fit, mapa gráfico y fragmentación interna y externa (KB y %).
- Toda petición de la UI se convierte en un `IPCMessage` que enruta el Kernel; `process` y `memory` no se importan entre sí.
- Una simulación independiente por pestaña del navegador (cabecera `X-Session`).
- Los servidores se despachan por tick desde el Kernel (ejecución determinista); la UI consulta por REST.
