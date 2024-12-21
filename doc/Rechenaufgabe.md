# Rechenaufgabe

**Bestimmen Sie den theoretisch max. erzielbaren Durchsatz bei 10% Paketverlust und 10 ms Verzögerung mit dem SW-Protokoll und vergleichen diesen mit Ihrem Programm. Begründen Sie die Unterschiede.**

geg.:

- angenommene Datenrate $D = 1~\text{Mbit/s}$
- Packetübertragungszeit $T_p = \frac{L}{D} = (1400 \cdot 8~\text{Bit}) \div 1.000.000~\text{Bit/s}$
- Wartezeit $T_w = 2 \cdot 10~\text{ms} = 0,02~\text{s}$
- Paketverlustwahrscheinl. $P_{de} = 0,1$
- Paketverlustwahrscheinl. für ACK $P_{rü} = 0,1$

Formel für Effizienz des SW-Protokoll:
$$\eta_{sw} = \frac{T_p}{T_p + T_w} \cdot (1 - P_{de}) \cdot (1 - P_{rü})$$

Eingesetzt:
$$\eta_{sw} = \frac{0,0112~\text{s}}{0,0112~\text{s} + 0,02~\text{s}} \cdot (1-0,1) \cdot (1-0,1)$$ 

$$\eta_{sw} \approx 0,2918 \, \text{(29,18~\%)}$$

Das heißt wir würden bei einer Datenrate von $1~\text{Mbit/s}$ theoretisch nur $\text{29,18~\%}$ davon ausnutzen mit dem oben gennanten Parametern. Dies ergibt folgende effektive Datenrate:
$$D_{eff} = \eta_{sw} \cdot D $$

$$D_{eff} = 0,2918 \cdot 1~\text{Mbit/s} \approx 292~\text{Kbit/s}$$

Vergleich mit Programm:

Das Programm erreicht unter denselben Bedingungen eine Datenrate von $50,96~\text{Kbit/s}$ also ca. nur $\frac{1}{6}$ des maximalen theoretischen Durchsatzes.

Unterschiede können sein:

- Timeout geht durch Anpassung bei mehrmals verloreren Paketen hoch 
→ längeres Warten bis Neusendung
- Overhead durch UPD-Protokoll