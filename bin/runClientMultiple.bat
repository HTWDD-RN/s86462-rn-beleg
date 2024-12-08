@echo off
setlocal enabledelayedexpansion

:: Ordnerpfad
set "SOURCE_FOLDER=D:\user\Eric\Musik\MVG"

:: IP und Port des Servers
set "SERVER=192.168.178.76"
set "PORT=1337"

:: Pfad zur JAR-Bibliothek und Hauptklasse
set "CLASSPATH=.;..\libs\guava-33.3.1-jre.jar"
set "MAIN_CLASS=FileCopy"

:: Alle Dateien im Ordner durchlaufen
for %%F in ("%SOURCE_FOLDER%\*.*") do (
    echo Sende Datei: %%F
    java -cp !CLASSPATH! !MAIN_CLASS! client !SERVER! !PORT! "%%F" 1
    
)

echo Alle Dateien erfolgreich übertragen!
pause
