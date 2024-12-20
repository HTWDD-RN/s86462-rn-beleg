echo \usepackage{ngerman} > temp_header.tex
pandoc -s -V documentclass=scrartcl --include-in-header=temp_header.tex -o Funktionsweise.tex Funktionsweise.md
del temp_header.tex
pause