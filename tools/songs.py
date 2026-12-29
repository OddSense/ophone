#!/usr/bin/env python3
"""Writes the list of songs for the music app. They're the game's own files, so only where they are, how long they take, and which album they're from is in the mod.
What they're called and who made them, the game knows by itself. The covers have to be there already, see art.py, as the player takes its colors from them. Needs Pillow."""
import json, os, struct
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.expanduser('~/.gradle/caches/fabric-loom/assets')
INDEX, OUT = '1.21.11-29.json', os.path.join(HERE, '../src/main/resources/assets/ophone/songs.json')

# The songs in the order of the album. The ones after "disc" are on music discs.
ALBUMS = [
    ('alpha', 'Volume Alpha', 'C418', 2011, 'key subwoofer_lullaby living_mice haggstrom minecraft oxygene mice_on_venus dry_hands wet_hands clark disc:13 sweden disc:cat danny'),
    ('beta', 'Volume Beta', 'C418', 2013, 'end/alpha nether/dead_voxel creative/blind_spots menu:moog_city_2 nether/concrete_halls creative/biome_fest menu:mutation creative/haunt_muskie nether/warmth menu:floating_trees creative/aria_math '
             'nether/ballad_of_the_cats creative/taswell menu:beginning_2 creative/dreiton end/the_end disc:chirp disc:wait disc:mellohi disc:stal disc:strad disc:11 disc:ward disc:mall disc:blocks disc:far'),
    ('boss', 'Boss', 'C418', 2016, 'end/boss'),
    ('aquatic', 'Update Aquatic', 'C418', 2018, 'water/dragon_fish water/shuniji water/axolotl'),
    ('nether', 'Nether Update', 'Lena Raine', 2020, 'nether/nether_wastes/rubedo nether/crimson_forest/chrysopoeia nether/soulsand_valley/so_below disc:pigstep'),
    ('caves', 'Caves & Cliffs', 'Lena Raine, Kumi Tanioka', 2021, 'stand_tall left_to_bloom one_more_day infinite_amethyst wending an_ordinary_day comforting_memories floating_dream disc:otherside'),
    ('wild', 'The Wild Update', 'Lena Raine, Samuel Åberg', 2022, 'ancestry swamp/aerie swamp/firebugs swamp/labyrinthine disc:5'),
    ('trails', 'Trails & Tales', 'Aaron Cherof', 2023, 'echo_in_the_wind a_familiar_room bromeliad crescent_dunes disc:relic'),
    ('trials', 'Tricky Trials', 'Various Artists', 2024, 'featherfall watcher puzzlebox disc:precipice eld_unknown deeper endless disc:creator disc:creator_music_box komorebi pokopoko yakusoku'),
    ('chicken', 'Lava Chicken', 'Hyper Potions', 2025, 'disc:lava_chicken'),
    ('skies', 'Chase the Skies', 'Amos Roddy', 2025, 'fireflies below_and_above broken_clocks lilypad os_piano disc:tears'),
]

def length(file):
    """In seconds: the last page of the file says how many samples there are, and the first one how many of them take a second."""
    data = open(file, 'rb').read()
    rate = struct.unpack_from('<I', data, data.index(b'\x01vorbis') + 12)[0]
    return struct.unpack_from('<q', data, data.rindex(b'OggS') + 6)[0] / rate

def colors(id):
    """Of the upper and the lower part of the cover."""
    cover = Image.open(os.path.join(HERE, '../src/main/resources/assets/ophone/textures/gui/album', id + '.png')).convert('RGB')
    return ['%02x%02x%02x' % cover.crop((0, y, cover.width, y + cover.height // 3)).resize((1, 1), Image.BOX).getpixel((0, 0)) for y in (0, cover.height * 2 // 3)]

objects = json.load(open(f'{ASSETS}/indexes/{INDEX}'))['objects']
left = {name for name in objects if name.startswith(('minecraft/sounds/music/', 'minecraft/sounds/records/'))}
albums = []
for id, title, artist, year, names in ALBUMS:
    songs = []
    for name in names.split():
        kind, _, rest = name.rpartition(':')
        path = {'': 'music/game/', 'menu': 'music/menu/', 'disc': 'records/'}[kind] + rest
        whole = f'minecraft/sounds/{path}.ogg'
        left.remove(whole)
        code = objects[whole]['hash']
        songs.append({'path': path, 'seconds': round(length(f'{ASSETS}/objects/{code[:2]}/{code}'), 1)})
    albums.append({'id': id, 'title': title, 'artist': artist, 'year': year, 'colors': colors(id), 'songs': songs})
assert not left, left
json.dump(albums, open(OUT, 'w'), ensure_ascii=False, indent=1)
print(sum(len(a['songs']) for a in albums), 'songs on', len(albums), 'albums,', round(sum(s['seconds'] for a in albums for s in a['songs']) / 3600, 1), 'hours')
