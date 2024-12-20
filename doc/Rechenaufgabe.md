# Rechenaufgabe

**Bestimmen Sie den theoretisch max. erzielbaren Durchsatz bei 10% Paketverlust und 10 ms Verzögerung mit dem SW-Protokoll und vergleichen diesen mit Ihrem Programm. Begründen Sie die Unterschiede.**

Gegeben:

- $\text{MTU} = 1400 \, \text{Byte} = 11200 \, \text{Bit}$
- $\text{tRTT} = 10 \, \text{ms} = 0,01 \, \text{s}$
- $\text{P} = 0,1$

Gesucht:
$R$

Die Formel lautet:

$$
R = \frac{\text{MTU}}{\text{tRTT}} \times (1 - P)
$$

Einsetzen der Werte:

$$
R = \frac{11200 \, \text{Bit}}{0,01 \, \text{s}} \times (1 - 0,1) = 10008000 \, \text{Bit/s} = 1008 \, \text{Kbit/s}
$$

Das Programm im Vergleich schafft nur 50,96 Kbit/s, also ca. $\frac{1}{20}$ vom theor. Maximum.
Unterschiede können sein:

- Timeout geht durch Anpassung bei mehrmals verloreren Paketen hoch 
→ längeres Warten bis Neusendung
- Overhead durch UPD-Protokoll