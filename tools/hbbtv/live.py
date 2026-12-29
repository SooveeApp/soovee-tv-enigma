"""Puts live.js into ORB's joined player, just before it starts: live.py <player.js> <live.js>"""
import sys

START, FROM, TO = '\nhbbtv.native.initialise();', '\n// soovee live\n', '// soovee live end\n'
player, live = (open(name, encoding='utf-8').read() for name in sys.argv[1:3])
if FROM in player:
    player = player[:player.index(FROM)] + player[player.index(TO) + len(TO) - 1:]
assert player.count(START) == 1
with open(sys.argv[1], 'w', encoding='utf-8') as out:
    out.write(player.replace(START, FROM + live + TO + START[1:]))
