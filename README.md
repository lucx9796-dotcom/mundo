# Mundos (saves) — Fabric 26.4, Java 25

Vários saves no mesmo servidor dedicado. Mod único, sem o Eclipse; a Fantasy vai dentro do jar.

> **Ainda não compilado contra o Minecraft nem testado em jogo.** Use em uma cópia do mundo, com backup.

## Compilar e instalar
`.\gradlew.bat build` (Windows) ou `./gradlew build`. O jar é `build/libs/saves-0.1.2.jar` (não o `-sources`).
Coloque em `mods/` junto com a Fabric API. Depois de compilar, `python tools/verify_mixins.py` confere os mixins.

**Não instale junto com o jar do Eclipse.** O Eclipse adaptado já traz este mod dentro, e o Eclipse
original não separa o próprio estado por grupo (relíquias, dinâmica etc. se misturariam).
Outros mods que guardam dados próprios também os compartilham entre os grupos.

## Comandos
| Comando | Nível | Efeito |
|---|---|---|
| `/world list`, `/world info [grupo]` | 2 | consulta |
| `/world tp <grupo> [jogadores]` | 2 | troca de grupo |
| `/world create <id> [seed] [preset]` | 3 | novo grupo |
| `/world import <id> <pasta>` | 3 | copia um save 26.x parado |
| `/world setspawn` | 3 | spawn do grupo |
| `/world save [grupo]` | 3 | grava o grupo |
| `/world unload <grupo>`, `/world load <grupo>` | 3 | fecha e reabre |
| `/world delete <grupo> confirmar` | 3 | move para `world/saves_groups/.lixeira/` |

O mundo atual é o grupo `principal` e não pode ser apagado nem descarregado.
Separados por grupo: dimensões, inventário, Ender Chest, XP, avanços, estatísticas, gamerules,
dificuldade, clima e borda. Compartilhados: datapacks, placar, times, bossbars, mapas, chat, bans e OP.

## Limitações
- Gamerules lidas pelo vanilla direto do servidor seguem o principal; algumas só atualizam ao relogar.
- Clima com ciclo simplificado. `/worldborder` vale para a dimensão atual; testar se persiste.
- Nether/End usam o relógio do principal.
- Sugestões de nomes mostram todos. `msg`, `kick`, `tag`, `summon`, `setblock` e `execute in` alcançam outros grupos.
- Sem phantoms, patrulhas, mercador errante, gatos de vila e cercos nos grupos.

## Testar antes de usar
Ir e voltar entre grupos com inventário cheio; reiniciar estando em um grupo; portais e morte;
`tp`, `kill`, `execute` como OP; `give` e `effect`; `save`, `unload`, `load`, `delete`; `/function`;
e conferir que o `principal` não mudou.
