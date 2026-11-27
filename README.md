# minikernel-web-so

Simulador web de un **minikernel con arquitectura de microkernel** para Sistemas Operativos (Grupo 82), Universidad Distrital Francisco José de Caldas.

## Integrantes
| Nombre | Código |
|---|---|
| Gabriela Martínez Silva | 20231020205 |
| Carol Stefanya Velasco Rodríguez | 20231020215 |
| Kaleth Molina Díaz | 20232020096 |
| Camilo Andrés Gamez Camino | 20231020193 |

Docente: Gerald Breek Fuenmayor Rivadeneira

## Arquitectura
El núcleo (`kernel`) solo ofrece reloj, planificación de CPU, enrutamiento de mensajes IPC e interrupciones. Cinco servidores en espacio de usuario se comunican únicamente con `IPCMessage` a través del núcleo:

- `process`: procesos, PCB, planificación (RR, prioridades, SJF, SRTF), IPC, semáforos, Banquero.
- `memory`: particiones fijas y variables (First/Best/Worst-Fit), fragmentación.
- `file`: sistema de archivos jerárquico (FAT o inodos), CRUD, permisos rwx.
- `io`: disco (FCFS, SSTF, SCAN, C-SCAN), interrupciones, DMA, sockets.
- `security`: usuarios, roles, ACL, auditoría (todas las operaciones piden permiso por `SEC_CHECK`).

`persistence` guarda usuarios, auditoría, disco y archivos en H2 vía JDBC. `web` contiene la clase `Api` (REST, una sesión por cabecera `X-Session`) y el adaptador Spring Boot.

## Tecnologías
Java 17, Spring Boot 3.3, REST con sondeo por tick, JDBC + H2, HTML/CSS/JavaScript sin dependencias.

## Estructura
```
backend/    Kernel, servidores, persistencia, pruebas (src/test) y pom.xml
frontend/   Cliente web (pestañas Procesos, Memoria, Archivos, E/S, Seguridad, Registros)
docs/
  avance1/  Informe del Avance 1
  avance2/  Informe del Avance 2
  entrega-final/  Informe técnico final (PDF/LaTeX), figuras, PlantUML, guion de sustentación
```

## Cómo ejecutar
```
cd backend
mvn spring-boot:run
```
Abrir http://localhost:8080 e iniciar sesión (`root/root123`, `user/user123`, `guest/guest`). La base H2 queda en `backend/data/` (no se versiona).

Sin Maven, solo con JDK 17+ y el jar de H2 (`com.h2database:h2:2.2.224`):
```
cd backend
javac -encoding UTF-8 -cp h2-2.2.224.jar -d out $(find src/main -name "*.java" ! -name MinikernelApplication.java ! -name ApiController.java)
java -cp out:h2-2.2.224.jar edu.udistrital.minikernel.dev.DevServer 8080 ../frontend
```
(En Windows use `;` en lugar de `:` en el classpath.)

## Pruebas
```
javac -encoding UTF-8 -cp h2-2.2.224.jar -d out $(find src -name "*.java" ! -name MinikernelApplication.java ! -name ApiController.java)
java -cp out:h2-2.2.224.jar edu.udistrital.minikernel.SelfCheck     # 105 verificaciones
java -cp out:h2-2.2.224.jar edu.udistrital.minikernel.Experiment    # tablas del informe
```
`backend/src/test/ui_test_playwright.js` ejecuta 24 pruebas de interfaz con Playwright (`node ui_test_playwright.js <carpeta-capturas> http://localhost:8080`).

## Estado
| Entrega | Contenido | Estado |
|---|---|---|
| Avance 1 | Requerimientos, casos de uso, diagramas | Entregado |
| Avance 2 | Procesos y Memoria | Entregado |
| Entrega final | Archivos, E/S, Seguridad, persistencia, informe y sustentación | Listo para entregar |
