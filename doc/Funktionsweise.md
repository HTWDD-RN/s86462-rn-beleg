# Funktionsweise
## Zustandsdiagramme
Die folgenden zwei Diagramme zeigen jew. die möglichen Zustände von Client und Server. Diese wurden mit dem Online-Tool draw.io erstellt.
\vspace{1em}

![Client Zustand](Images/Client_Zustand.drawio.png){ width=90% }

![Server Zustand](Images/Server_Zustand.drawio.png){ width=100% }

## Probleme und Limitationen des Protokolls

- der CRC32 Check wird nur am Ende der Datei ausgeführt, wodurch die ganze Datei neu geschickt werden muss, selbst wenn nur ein Packet fehlerhaft ist
- das Stop-And-Wait Protokoll ist sehr ineffizient
→ durch das viele Warten auf das ACK geht die Datenrate in den Keller je größer die RTT ist

## Feedback Belegaufgabe

Die Aufgabe war auf jeden Fall eine Herausforderung. Es sieht einfach aus auf den ersten Blick, aber dadurch das man es selbst programmieren muss, merkt man erstmal wieviel man machen muss, bis etwas fehlerfrei funktioniert.\
Der Einstieg war etwas verwirrend durch diese vielen ineinandergeschachtelten Klassen und da wir in Java noch nicht viel programmiert haben. Mir war außerdem am Anfang nicht wirklich klar ist was ein paar der verschiedenen Funktionen machen und manche Funktionen hatten keine Dokumentation. Hier könnte man die Javadoc Dokumentation noch ausführlicher schreiben.