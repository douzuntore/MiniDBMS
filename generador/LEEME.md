# Generador de datos de prueba (aerolínea regional)

`GeneradorAerolinea.java` es un programa **aparte** del Mini DBMS: no usa ninguna clase del paquete
`dbms`, no está en `src/` y no entra en `DBMS.jar`. Solo escribe archivos CSV. La estructura de los
archivos se define desde la interfaz del DBMS y los datos se cargan con **Cargar Registros de Prueba**,
que lee el CSV en flujo. Así nada del caso de prueba queda escrito en el código del DBMS.

## Requisitos

JDK 21 o superior (el mismo que pide el proyecto). Sirve el JDK que trae NetBeans
(`C:\Program Files\Apache NetBeans\jdk\bin`).

## Compilar y ejecutar (desde la carpeta raíz del repositorio)

```
javac -encoding UTF-8 -d generador/bin generador/GeneradorAerolinea.java
java -cp generador/bin GeneradorAerolinea datos_prueba
```

Parámetros: `GeneradorAerolinea <carpetaSalida> [cantidadReservas] [semilla]`

| Ejemplo | Resultado |
|---|---|
| `java -cp generador/bin GeneradorAerolinea datos_prueba` | 10,000 reservas, semilla 2026 |
| `java -cp generador/bin GeneradorAerolinea datos_100k 100000` | 100,000 reservas (punto extra) |
| `java -cp generador/bin GeneradorAerolinea otros 10000 7` | otros datos (otra semilla) |

La misma semilla siempre genera exactamente los mismos datos.

## Archivos generados

| Archivo | Para qué sirve |
|---|---|
| `Aeropuertos.csv` | 50 aeropuertos |
| `Vuelos.csv` | 1,000 vuelos de 2026; los últimos 20 no tienen reservas |
| `Pasajeros.csv` | 5,000 pasajeros; ~15 % sin correo (campo opcional vacío) |
| `Reservas.csv` | reservas pedidas; ~20 % `Cancelada`; `Observaciones` de 0 a 300 bytes, algunas con comas, comillas, `;` y `\|` |
| `Reservas_nuevas.csv` | reservas para insertar **después** de borrar las canceladas; mitad con `Observaciones` cortas (0–60 bytes) y mitad largas (200–300 bytes) para comparar first-fit, best-fit y worst-fit |
| `Reservas_invalidas.csv` | 9 filas que el DBMS debe **rechazar**: VueloID y PasajeroID inexistentes, ReservaID repetido, asiento de más de 4 bytes, fecha inexistente, precio y entero mal escritos, Observaciones de más de 300 bytes, llave primaria vacía |
| `resumen.txt` | valores concretos para la demostración (vuelo con más reservas, vuelos que se pueden borrar, cuántas canceladas, cuántos vuelos hay en marzo) |

Formato CSV: primera fila con los nombres de los campos, separador coma, texto entre comillas si lleva
comas o comillas, fechas `dd/mm/aaaa`, booleanos `1/0`, decimales con punto, UTF-8.

## Archivos a definir desde la interfaz (en este orden)

Los nombres de campo deben ser iguales a los encabezados del CSV (no importan mayúsculas).

**Aeropuertos**: AeropuertoID Texto(3) llave primaria · Nombre Texto(80) · Ciudad Texto(60) · Pais Texto(40) · ZonaHoraria Texto(40)

**Vuelos**: VueloID Entero llave primaria · NumeroVuelo Texto(8) · OrigenID Texto(3) foránea → Aeropuertos · DestinoID Texto(3) foránea → Aeropuertos · FechaSalida Fecha índice no único · DuracionMin Entero · Capacidad Entero · EstadoVuelo Texto(15) · TarifaBase Decimal

**Pasajeros**: PasajeroID Entero llave primaria · NombreCompleto Texto(100) · Documento Texto(20) índice único · Nacionalidad Texto(40) · FechaNacimiento Fecha · Correo Texto(100) opcional · ViajeroFrecuente Booleano

**Reservas**: ReservaID Entero llave primaria · PasajeroID Entero foránea → Pasajeros · VueloID Entero foránea → Vuelos, índice no único · Asiento Texto(4) · Clase Texto(15) · EstadoReserva Texto(15) índice no único · FechaReserva Fecha · Precio Decimal · Observaciones Texto(300) opcional

Cargar en orden Aeropuertos → Vuelos → Pasajeros → Reservas, para que las llaves foráneas encuentren
sus registros.

## Secuencia de prueba sugerida

1. Cargar `Reservas.csv` y ver la información del archivo (tamaño, huecos, fragmentación).
2. Cargar `Reservas_invalidas.csv`: deben quedar 0 insertadas y 9 rechazadas, cada una con su motivo.
3. Buscar `VueloID=<vuelo con más reservas de resumen.txt>` (con y sin índice) y
   `FechaSalida=01/03/2026..31/03/2026` en Vuelos.
4. Borrar un vuelo de `resumen.txt` con reservas (se rechaza) y uno sin reservas (se borra).
5. Borrar las reservas con `EstadoReserva=Cancelada` y cargar `Reservas_nuevas.csv`: el archivo casi no
   crece porque se reutilizan los huecos.
6. Repetir 1, 5 con cada política (first-fit, best-fit, worst-fit) partiendo de los mismos CSV, y anotar
   tamaño, huecos, bytes libres y fragmentación de cada una para la documentación.
