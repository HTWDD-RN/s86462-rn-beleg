# Lernprotokoll

## 02.12. (Arbeitszeit: 6h)
- heute die übergebene Datei eingelesen
- immer 100 Byte gelesen und dann gesendet
- konnte die komplette Datei empfangen
\vspace{1em}
- werde als nächstes versuchen das angegebene Protokoll korrekt zu implementieren
- → Startpaket zuerst mit eigener Fkt.
\vspace{1em}
- Probleme:
- `get_ind_req()` gibt immer ein Byte-Array von Größe 65536 (RcvBufferSize) zurück
- → musste korrekte Länge ermitteln, indem man durch Array geht bis ein Null-Byte kommt

## 03.12. (Arbeitszeit: 8h)
- Startpaket implementiert und erfolgreich verschickt
- Probleme dabei:
- Java unterstützt keine unsignierten Datentypen → Guava installiert
- auch Bitmanipulation sind nötig, damit es nur einen Teil nimmt und den Rest ignoriert
- Bestätigungspakete implementiert
- zusätzlich viele Stop-and-Wait Funktionen vervollständigt
- insgesamt Senden+Serialisieren und Empfangen+Deserialisieren erfolgreich mit ByteBuffer
- Als nächstes: Datensenden funktioniert schon, muss aber vorher den Protokollheader entfernen, Größe richtig berechnen mit `getMTU()`

## 04.12. (Arbeitszeit 3h)
- CRC-Check beim Server eingebaut → Abbruch falls nicht gleich
- Probleme: musste verhindern, dass Server auch nach CRC-Fail, weitere Datenpakete vom Client akzeptiert
- → Server-State durch `resetState()` zurücksetzt, wodurch verhindert wird, dass für evtl. weitere Datenpakete der Startcheck **nicht** durchgeführt wird.

## 05.12. (Arbeitszeit 7h)
- Datenpakete senden und empfangen implementiert → CRC-Checks sowohl am Start als auch am Ende erfolgreich
- CheckedInputStream/CheckedOutputStream ist wirklich nützlich, um während des Einlesens die CRC32 zu berechnen
- Code Cleanup, Log-Ausgaben-Level verfeinert
- habe auch noch mal zum Test die Zeichenfolge "123456789" mit CRC32 durchgeschickt: 3421780262 ist 0xCBF43926 :)
\vspace{1em}
 - musste Größenberechnung der neuschreiben, vorher hatte ich einfach die Länge so ausgerechnet bis ich zu einem Nullbyte kam
- → funktioniert gut für Textdateien, nicht für Binärdateien!
- Server erkennt jetzt ob es sich um ein Datenpaket mit voller MTU-Größe, dem vorletzten Datenpaket mit nicht voller MTU-Größe und dem letzten Datenpaket mit der Checksum handelt
\vspace{1em}
- zum Test habe ich mal eine 8GB große Videodatei übertragen ohne Probleme :) 
→ Checksum stimmt
- → müsste dafür Variablen in long ändern
\vspace{1em}
- Fehlt noch: mit `getBackData()`, CRC32 zurück an Client senden am Ende der Übertragung
- Problem: wenn MTU kleiner als Datei ist, extra Fkt. ausführen → alle Paketmöglichkeiten in extra Fkt. packen
- als nächstes: in `waitForAck()` ein retry implementieren\
 → retryCounter = 20, receiveTimeout = 10000

## 06.12. (Arbeitszeit: 6h)
- Problem mit MTU kleiner als Datei behoben → einfach extra gehandelt, wenn getMTU > fileLen
- Checksum wird nun vom Server mithilfe des ACK Packets zurück an den Client gesendet, wo die CRC32 automatisch in backData geschrieben wird und mit `getBackData()` einfach abgerufen werden kann
- Probleme: hab bestimmt 1 Std. versucht aus dem ACK-Paket die CRC32 richtig zu lesen
→ hat endlich mit `int CRC32Int = (int) (CRC32Long >>> 24);` funktioniert
- hab auch noch den Timeout besser gehandelt
- auch mit dem idefix Server geredet und ich habe wohl das Protokoll korrekt implementiert!! → eine Datei kommt an
- → als nächstes vielleicht ein Display zur Datenübertragungsgeschw.\
100KB/1000KB (10%) → 100KB/s

## 07.12. (Arbeitszeit 9h)
- versuche jetzt Paketlosses zu verhindern
- schicke jetzt beim Client Datenpakete neu, wenn Timeout für ACK erreicht
- Problem ist, dass der Server ein Datenpaket zwar empfangen hat, aber dann einen Paket Loss beim ACK zurücksenden macht. Wodurch wir beim nächsten mal das selbe Paket senden und die PaketNr nicht mehr übereinstimmt und der Server die Übertragung abbricht.\
→ Lösung: Server prüft auf wiederholendes Paket
- auch wieder ein wenig auf dem idefix getestet und selbst bei verlorenen Paketen geht's jetzt weiter!
\vspace{1em}
- Datenrate für Client und Server hinzugefügt, welche jede Sek. aktualisiert wird\
→ realisiert mit Timer, welcher jede Sek. Fkt. aufruft 
- `resetDataRateDisplay()`-Fkt. hinzufügen für die `"\r"` Befehle nach Abbrüchen und am Ende
- → vielleicht als nächstes noch Fortschrittsleiste hinzufügen wie bei wget:\
  `75% [===========>     ] 12345KB @ 100kb/s`
- angepasst von C# Beispiel: https://stackoverflow.com/questions/852665/command-line-progress-bar-in-java

## 08.12. (Arbeitszeit: 5h)
- Problem behoben am Ende mit letzten CRC32: wenn repeated Paket empfangen, müssen diese ignoriert werden
- Fortschrittsleiste hinzugefügt, Größen (Giga-, Mega-, KiloBit) passen sich automatisch an, am Ende wird Durchschnittsdatenrate angezeigt:\
  ``28,01% [=======>                 ] @1,05Gb/s 1,94/6,92GB``\
  (localhost, MTU > 50000)
- noch ein wenig getestet, bei einer zu hohen Verzögerung kommen noch mehrere letzte Pakete beim Server an, wenn dieser schon mit dem Auftrag abgeschlossen hat
- MTU ist immer fest und kann nicht erkannt werden, wenn Client mit höherer oder niedriger sendet!!
- müssen empfangene Dateien in den /upload/ Ordner gepackt werden? → anscheinend nicht, aber wofür ist dann der String dir da?
- getestet mit Laptop als Client und Computer als Server → im Heimnetz ca. 2Mbit/s (MTU=1400), ca. 35Mbit/s (MTU=50000)

## 09.12. (Arbeitszeit: 3h)
- Problem mit Sonderzeichen beim Dateiname behoben (äöüß...)\
→ man muss die Länge des UTF-8 String nehmen und nicht die Anzahl der Zeichen im Dateiname für FileNameLen
- mit `dos2unix` manche Dateien angepasst und das lokale Testskript drüberlaufen lassen → funktioniert alles, musste aber den Check nach Binärdateien/UTF-8 Dateien auskommentieren, da es die Guava jar-Bibliothek als Testdatei erkennt, aber ich diese nicht weglassen kann
- als nächstes TCP-Algorithmus für Timeout Anpassungen

## 13.12. (Arbeitszeit: 6h)
- Problem mit dem Senden der ACK am Ende behoben bei repeated Paketen, erwarten nun bei `closeConnection()` max 10 Pakete und senden beim Empfangen mehrmals an Client zurück
- → Timeout hier ist 100ms, danach wieder auf 0 setzen!
\vspace{1em}
- Timeout wird nach RTT angepasst → nutzen RTO-Berechnung laut TCP mit estimatedRTT und devianceRTT
- Test mit Standard alpha/beta auf localhost: 0.05 loss; 0ms delay; 3,36MB Datei: 
  - ohne (feste 1000ms): 99,76Kb/s in 270,4s
  - mit: 431,74Kb/s in 62,4s
- Timeout weiter angepasst und alpha auf 0.05 und beta auf 0.25 gesetzt → sehr stabile 50MBit/s im Heimnetzwerk (vorher sehr instabil)

## 17.12. (Arbeitszeit: 4h)
- Zustandsdiagramme für Client und Server gezeichnet mit draw.io
- werde als nächstes auch noch weiter an der Dokumentation arbeiten und mir ein wenig LaTeX ansehen

## 18.12. (Arbeitszeit: 2h)
- Rechenaufgabe gemacht

## 20.12. (Arbeitszeit: 6h)
- Dokumentation mit `pandoc` von Markdown in LaTeX konvertiert
- LaTeX Dateien als PDF gerendert mit Dokumentklasse scrartcl
- weitere Dateien für Lernprotokoll, Funktionsweise und die Rechenaufgabe erstellt

## 21.12. (Arbeitszeit: 5h)
- bessere Fehlerbehandlung für Kommandozeilenargumente
- Rechenaufgabe angepasst