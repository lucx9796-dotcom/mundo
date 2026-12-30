#!/usr/bin/env python3
"""Confere os alvos dos Mixins contra o jar do Minecraft (rode depois de './gradlew build').

Verifica: classe alvo, método(s), referência INVOKE/FIELD dentro do método, @Shadow e @Accessor.
NÃO verifica parâmetros dos handlers nem @Local: isso só o Mixin, ao carregar a classe, confirma.
Uso: verify_mixins.py [jar...]   (sem argumentos, procura o jar no cache do Loom)
"""
import glob, os, pathlib, re, subprocess, sys, zipfile

def find_jars():
    probe = "net/minecraft/server/MinecraftServer.class"
    out = []
    ver = re.search(r"^minecraft_version=(\S+)", pathlib.Path("gradle.properties").read_text(), re.M)[1]
    for base in (os.path.expanduser("~/.gradle/caches/fabric-loom"), ".gradle/loom-cache"):
        for j in glob.glob(base + "/**/*.jar", recursive=True):
            if ver not in j: continue
            with zipfile.ZipFile(j) as z:
                if probe in z.namelist(): out.append(j)
    return sorted(out, key=lambda j: "merged" not in j)

def javap(cp, cls):
    r = subprocess.run([os.environ.get("JAVAP", "javap"), "-p", "-c", "-s", "-cp", cp, cls], capture_output=True, text=True)
    if r.returncode: return None
    methods, fields, current = {}, set(), None
    lines = r.stdout.splitlines()
    for i, line in enumerate(lines):
        nxt = lines[i + 1].strip() if i + 1 < len(lines) else ""
        if nxt.startswith("descriptor:"):
            desc, head = nxt.split()[1], line.strip().rstrip(";")
            if desc.startswith("("):
                name = head.split("(")[0].split()[-1]
                if name == cls or name == cls.replace("$", "."): name = "<init>"
                current = [desc, []]
                methods.setdefault(name, []).append(current)
            else:
                fields.add(head.split()[-1]); current = None
        elif current: current[1].append(line)
    return methods, fields

def referenced(code, owner_of_method, target):
    m = re.match(r"L([^;]+);([^(:]+)([(:].*)", target)
    if not m: return False
    owner, name, desc = m.groups()
    desc = desc.lstrip(":")
    names = [f"{owner}.{name}:{desc}", f'{owner}."{name}":{desc}']
    if owner == owner_of_method: names += [f" {name}:{desc}", f' "{name}":{desc}']
    return any(n in line for line in code for n in names)

def main():
    jars = sys.argv[1:] or find_jars()
    if not jars: sys.exit("jar do Minecraft não encontrado; passe o caminho como argumento")
    cp = os.pathsep.join(jars)
    problems, checked = [], 0
    for src in sorted(pathlib.Path(".").glob("**/src/main/java/**/*.java")):
        s = src.read_text(encoding="utf-8")
        head = re.search(r"^@Mixin\((.*?)\)\s*$", s, re.M)
        if not head: continue
        imports = {i.split(".")[-1]: i for i in re.findall(r"^import ([\w.]+);", s, re.M)}
        lit = re.search(r'targets\s*=\s*"([^"]+)"', head[1])
        if lit: cls = lit[1]
        else:
            ref = head[1].split(".class")[0].split("=")[-1].strip()
            first, *rest = ref.split(".")
            cls = imports.get(first, first) + "".join("$" + r for r in rest)
        info = javap(cp, cls)
        checked += 1
        if info is None:
            problems.append(f"{src}: classe não encontrada: {cls}"); continue
        methods, fields = info
        internal = cls.replace(".", "/")
        # anotações de injeção, inclusive as de várias linhas
        for a in re.finditer(r"@(Inject|ModifyReturnValue|ModifyExpressionValue|WrapOperation|WrapMethod|Redirect|ModifyArg|ModifyVariable|ModifyConstant)\(", s):
            depth, j = 1, a.end()
            while depth and j < len(s):
                depth += (s[j] == "(") - (s[j] == ")") if s.count('"', a.end(), j) % 2 == 0 else 0
                j += 1
            body = s[a.end():j - 1]
            sel = re.search(r'method\s*=\s*(\{[^}]*\}|"[^"]*")', body)
            if not sel: continue
            optional = "require = 0" in body
            found = []
            for spec in re.findall(r'"([^"]*)"', sel[1]):
                name, _, desc = spec.partition("(")
                hits = [m for m in methods.get(name, []) if not desc or m[0] == "(" + desc]
                if not hits and not optional: problems.append(f"{src}: método ausente: {cls}.{spec}")
                found += hits
            target = re.search(r'target\s*=\s*"([^"]+)"', body)
            if target and found and not optional and not any(referenced(m[1], internal, target[1]) for m in found):
                problems.append(f"{src}: {cls}: referência ausente dentro do método: {target[1]}")
        for name in re.findall(r"@Shadow(?:\s+@\w+)*\s+[^;(=]*?(\w+)\s*[;(]", s):
            if name not in fields and name not in methods: problems.append(f"{src}: @Shadow ausente: {cls}.{name}")
        for name in re.findall(r'@Accessor\("(\w+)"\)', s):
            if name not in fields: problems.append(f"{src}: @Accessor ausente: {cls}.{name}")
        for ret, name in re.findall(r"@Accessor\s+([\w<>?, \[\]]+?)\s+(\w+)\(", s):
            field = re.sub(r"^.*?\$", "", name)
            field = re.sub(r"^(get|is|set)", "", field); field = field[:1].lower() + field[1:]
            if field not in fields: problems.append(f"{src}: @Accessor ausente: {cls}.{field}")
    print("\n".join(problems) if problems else "Nenhum problema encontrado.")
    print(f"{checked} mixins conferidos, {len(problems)} problema(s).")
    sys.exit(1 if problems else 0)

if __name__ == "__main__": main()
