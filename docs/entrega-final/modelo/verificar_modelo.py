# -*- coding: utf-8 -*-
"""Verifica que el modelo (clases, metodos, atributos y tipos de mensaje) coincide con el codigo Java.
Uso: python verificar_modelo.py <carpeta backend/src/main/java>"""
import re, sys, glob, os
from modelado import CLASES, MENSAJES

root = sys.argv[1] if len(sys.argv) > 1 else "../../../backend/src/main/java"
files = {os.path.basename(f)[:-5]: open(f, encoding="utf-8").read() for f in glob.glob(root + "/**/*.java", recursive=True)}
alltext = "\n".join(files.values())
NESTED = {"User": "SecurityController"}
errs, nm, na = [], 0, 0
for n, st, attrs, mets, _ in CLASES:
    src = files.get(n) or files.get(NESTED.get(n, ""))
    if src is None:
        errs.append("clase sin archivo Java: " + n); continue
    if not re.search(r"\b(class|interface|enum)\s+%s\b" % n, src):
        errs.append("declaracion de clase no encontrada: " + n)
    if st == "abstract" and not re.search(r"abstract\s+class\s+%s\b" % n, src): errs.append("no es abstracta: " + n)
    if st == "interface" and not re.search(r"interface\s+%s\b" % n, src): errs.append("no es interfaz: " + n)
    for m in mets:
        name = m.split("(")[0].lstrip("+-#")
        nm += 1
        if not re.search(r"\b%s\s*\(" % re.escape(name), src): errs.append("metodo inexistente: %s.%s" % (n, name))
    for a in attrs:
        name = a.lstrip("+-#").split(":")[0].strip()
        na += 1
        if not re.search(r"\b%s\b" % re.escape(name), src): errs.append("atributo inexistente: %s.%s" % (n, name))
modelo = set()
for t, _, _ in MENSAJES:
    modelo |= {x.strip() for x in t.split("/")}
literales = set(re.findall(r'"((?:PROC|IPC|SEM|BANKER|MEM|FS|IO|NET|SEC|SCHED|IRQ)(?:_[A-Z]+)+)"', alltext))
ignorar = {"MEM_VIOLACION", "SEC_CHECK_REPLY", "MEM_ALLOC_REPLY"}   # evento de auditoria y respuestas
literales |= {"IRQ"} if re.search(r"case \"IRQ\"", alltext) else set()
literales = {l for l in literales if not l.endswith("_REPLY") and l not in ignorar}
for t in sorted(modelo - literales): errs.append("mensaje del modelo ausente en el codigo: " + t)
for t in sorted(literales - modelo): errs.append("mensaje del codigo ausente en el modelo: " + t)
print("clases:", len(CLASES), "| metodos:", nm, "| atributos:", na, "| tipos de mensaje:", len(modelo))
print("INCONSISTENCIAS:", len(errs))
for e in errs: print("  -", e)
sys.exit(1 if errs else 0)
