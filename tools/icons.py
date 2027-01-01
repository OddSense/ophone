#!/usr/bin/env python3
"""Every app's icon next to the real one in Apple's store today, on one sheet to look at before a new version: icons.py <folder>. Needs Pillow.
Around New Year and other days the real ones have a banner that doesn't belong on ours. Settings and the App Store itself aren't in the store.
Apple Music stays pink: the user likes that better than Apple's black and white one."""
import json, os, sys, urllib.parse, urllib.request
from concurrent.futures import ThreadPoolExecutor
from PIL import Image, ImageDraw
HERE = os.path.dirname(os.path.abspath(__file__)); OURS = os.path.join(HERE, '../src/main/resources/assets/ophone/textures/gui'); OUT = sys.argv[1]
APPLE = {'calendar': 1108185179, 'clock': 1584215688, 'notes': 1110145109, 'calculator': 1069511488, 'weather': 1069513131, 'memos': 1069512134, 'camera': 1584216193, 'photos': 1584215428, 'maps': 915056765, 'applemusic': 1108187390,
         'fitness': 1208224953, 'calls': 1146562108, 'messages': 1146560473, 'compass': 1067456176, 'contacts': 1069512615, 'findmy': 1514844621, 'reminders': 1108187841, 'wallet': 1160481993, 'freeform': 6443742539, 'measure': 1383426740}
OTHERS = {'roblox': 431946152, 'chess': 329218549, 'capcut': 1500855883, 'doordash': 719972451, 'uber': 368677368, 'ubereats': 1058959277, 'hulu': 376510438, 'max': 1666653815, 'pluto': 751712884, 'prime': 545519333, 'appletv': 1174078549, 'tubi': 886445756, 'crunchyroll': 329913454,
          'snapchat': 447188370, 'googlevoice': 318698524, 'youtube': 544007664, 'discord': 985746746, 'paramount': 530168168, 'netflix': 363590051, 'spotify': 324684580, 'ytmusic': 1017492454, 'shazam': 284993459, 'minecraft': 479516143}
# These are the phone's own, or Apple doesn't have them in the store (anymore).
OWN = {'jukebox', 'cubit', 'blocks', 'debugger', 'settings', 'store', 'clips'}
SEARCH = {'tiktok': ('TikTok', 'TikTok'), 'instagram': ('Instagram', 'Instagram'), 'google': ('Google', 'Google'), 'chatgpt': ('ChatGPT', 'OpenAI'), 'claude': ('Claude by Anthropic', 'Anthropic'), 'gemini': ('Google Gemini', 'Google'),
          'gmail': ('Gmail - Email by Google', 'Google'), 'amazon': ('Amazon Shopping', 'AMZN'), 'twitch': ('Twitch: Live Streaming', 'Twitch'), 'nytgames': ('NYT Games: Word Games & Sudoku', 'New York'), 'duolingo': ('Duolingo - Language Lessons', 'Duolingo'),
          'libby': ('Libby, by OverDrive', 'OverDrive'), 'disney': ('Disney+', 'Disney'), 'peacock': ('Peacock TV: Stream TV & Movies', 'Peacock'), 'geometry': ('Geometry Dash', 'RobTop')}
def ask(what, **how): return json.load(urllib.request.urlopen(f'https://itunes.apple.com/{what}?' + urllib.parse.urlencode({**how, 'country': 'us'}), timeout=20))['results']
def found(name):
    term, seller = SEARCH[name]
    return name, next((r for r in ask('search', term=term, entity='software', limit=8) if seller.lower() in r['sellerName'].lower()), None)
def fetch(one):
    name, result = one
    if result: open(os.path.join(OUT, name + '.png'), 'wb').write(urllib.request.urlopen(result['artworkUrl512'].replace('512x512bb.jpg', '1024x1024bb.png'), timeout=30).read())
    return name, bool(result)
os.makedirs(OUT, exist_ok=True); ids = {**APPLE, **OTHERS}; by = {r['trackId']: r for r in ask('lookup', id=','.join(map(str, ids.values())))}
with ThreadPoolExecutor(4) as pool: got = dict(pool.map(fetch, [(n, by.get(i)) for n, i in ids.items()] + list(pool.map(found, SEARCH))))
every = {f[:-9] for f in os.listdir(OURS) if f.endswith('_mono.png')}; print('never compared:', sorted(every - OWN - set(got)) or 'none')
print('not found:', [n for n, there in got.items() if not there] or 'none')
Z, ACROSS = 150, 5; names = [n for n, there in got.items() if there]; mask = Image.new('L', (Z * 4, Z * 4), 0); ImageDraw.Draw(mask).rounded_rectangle((0, 0, Z * 4 - 1, Z * 4 - 1), Z * .9, fill=255); mask = mask.resize((Z, Z), Image.LANCZOS)
sheet = Image.new('RGB', (ACROSS * (2 * Z + 18), -(-len(names) // ACROSS) * (Z + 24)), (90, 96, 120)); draw = ImageDraw.Draw(sheet)
for i, name in enumerate(names):
    x, y = i % ACROSS * (2 * Z + 18) + 6, i // ACROSS * (Z + 24) + 18; draw.text((x, y - 14), name + '   real | ours', fill='white')
    for k, folder in enumerate((OUT, OURS)): sheet.paste(Image.open(os.path.join(folder, name + '.png')).convert('RGB').resize((Z, Z), Image.LANCZOS), (x + k * (Z + 3), y), mask)
sheet.save(os.path.join(OUT, 'sheet.png')); print(os.path.join(OUT, 'sheet.png'), len(names))
