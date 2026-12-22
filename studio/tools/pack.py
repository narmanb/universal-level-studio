"""Build an offline game pack, or regenerate the bundled example with --demo."""
import json
import math
import sys
import zipfile
from pathlib import Path


def build(source, output):
    manifest = json.loads((source / 'pack.json').read_text())
    files = ['pack.json'] + sorted({a['image'] for a in manifest['assets'] if 'image' in a})
    with zipfile.ZipFile(output, 'w', zipfile.ZIP_DEFLATED) as z:
        for name in files:
            path = (source / name).resolve()
            if not path.is_relative_to(source.resolve()):
                raise ValueError(name)
            z.writestr(zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0)), path.read_bytes(),
                       compress_type=zipfile.ZIP_DEFLATED)


def demo(root):
    from PIL import Image
    (root / 'assets').mkdir(parents=True, exist_ok=True)
    atlas = Image.new('RGBA', (64, 64))
    ids = ['grass'] + [f'bank-{i}' for i in range(1, 15)] + ['water']
    layers = [dict(id=k, name=k.title(), kind='tile' if k=='ground' else 'object')
              for k in ['ground', 'props', 'actors', 'regions']]
    assets, entities = [], []
    for mask, key in enumerate(ids):
        left, top = mask % 4 * 16, mask // 4 * 16
        assets.append(dict(id=key, displayName=key.title(), category='Terrain' if mask in (0,15)
                           else 'Terrain/Banks', kind='tile', defaultLayerId='ground',
                           image='assets/banks.png', frame=[left, top, 16,16],
                           corners=['water' if mask & (1<<i) else 'grass' for i in range(4)]))
        a,b,c,d = [int(bool(mask & (1<<i))) for i in range(4)]
        for x in range(16):
            for y in range(16):
                u,v = x/15, y/15
                depth = (a*(1-u)+b*u)*(1-v)+(c*(1-u)+d*u)*v
                fleck = (x*17 + y*29 + x*y) % 37
                color = ('2a85bc' if fleck>3 else '49aada') if depth>.6 else (
                         '8bddde' if depth>.5 else 'f6d788' if depth>.39 else
                         '44905b' if depth>.29 else '72b962' if fleck>3 else '91cf69')
                atlas.putpixel((left+x,top+y), (*bytes.fromhex(color),255))
    atlas.save(root/'assets/banks.png')
    palette = dict(k='202338', y='ffcd55', w='fff0cd', b='4657af', r='d75143', p='a568d1',
                   s='dd99f2', o='9d4832', t='e9843e', m='55dbac')
    sprites = {
        'scout':"""
.....kkkkk......
....krryyyk.....
...krrryyyyk....
...krrrrrrrk....
..kkkkkkkkkkk...
..kookwwwwok....
...kowkwkwok....
...kowwwwwwk....
....krrrrrk.....
...kbbyyybbk....
..kwkbbbbbkwk...
..kkkooyookkk...
....kbbkbbk.....
....kookook.....
...kkkkkkkkk....
................""",
        'slime':"""
................
................
................
................
.......kk.......
......ksk.......
....kksskkk.....
...kswsspppk....
..kswsppppppk...
..ksppkppkppk...
.kssppkppkpppk..
.kpppppppppppk..
.kppppbbbbbppk..
..kbbbbbbbbbk...
...kkkkkkkkk....
................""",
        'chest':"""
................
................
................
................
...kkkkkkkkkk...
..kyyttttttyyk..
.kyoyttttttyoyk.
.kyoyooooooyoyk.
.kkkkkyyyykkkkk.
.kyyykykkykyyyk.
.kyookyyyykooyk.
.kyoookkkkoooyk.
.kyooooooooooyk.
.kyyyyyyyyyyyyk.
.kkkkkkkkkkkkkk.
................"""}
    specs = [
        ('scout','Player/Start','actors','entity', [dict(id='spawn',label='Spawn name',type='string',default='main')]),
        ('slime','Enemies/Marsh','actors','entity', [
            dict(id='health',label='Health',type='integer',default=25,min=1,max=999),
            dict(id='behavior',label='Behavior',type='enum',options={'idle':'Idle','patrol':'Patrol'},default='patrol'),
            dict(id='respawn',label='Respawn',type='boolean',default=False)]),
        ('chest','Objects','props','entity',[dict(id='loot',label='Loot table',type='string',default='bronze')]),
        ('exit','Regions','regions','trigger',[dict(id='target',label='Target map ID',type='map',default='')]),
        ('wall','Regions','regions','collision',[])]
    for key,folder,layer,kind,fields in specs:
        a=dict(id=key, displayName=key.title(), category=folder, kind=kind, entityTypeId=key,
               defaultLayerId=layer, tags=[kind, 'player' if key=='scout' else key])
        if key in sprites:
            image=Image.new('RGBA',(16,16))
            for y,row in enumerate(sprites[key].strip().splitlines()):
                for x,pixel in enumerate(row):
                    if pixel!='.':
                        image.putpixel((x,y),(*bytes.fromhex(palette[pixel]),255))
            a['image']=f'assets/{key}.png'
            image.save(root/a['image'])
        assets.append(a)
        entities.append(dict(typeId=key,fields=fields,maxInstances=1 if key=='scout' else 0))
    version = dict(schemaVersion=1,packId='studio.reedbank',packVersion='1.0.0')
    m=dict(**version,mapId='landing',name='Reedbank Landing',width=18,height=22,
           notes='Scout starts west of the stream. The chest is on the east bank.',
           layers=[dict(l,objects=[]) for l in layers])
    def water(x,y):
        return abs(x-9-2*math.sin(y*.38)) < 2.1
    m['layers'][0]['tiles']=[ids[sum(1<<i for i in range(4) if water(x+i%2,y+i//2))]
                             for y in range(m['height']) for x in range(m['width'])]
    for key,layer,x,y in [('scout',2,3,9),('slime',2,13,12),('chest',1,14,5),('wall',3,2,16)]:
        m['layers'][layer]['objects'].append(dict(instanceId=key+'-1',typeId=key,assetId=key,
                                                x=x*16+8,y=y*16,width=16,height=16,properties={}))
    pack=dict(**version,displayName='Reedbank',tileWidth=16,tileHeight=16,
              layers=layers,assets=assets,entities=entities,starterMaps=[m])
    (root/'pack.json').write_text(json.dumps(pack,indent=2)+'\n')


if __name__=='__main__':
    if sys.argv[1:]==['--demo']:
        root=Path(__file__).resolve().parents[1]
        demo(root/'demo')
        build(root/'demo',root/'src/main/assets/Reedbank.zip')
    else:
        build(Path(sys.argv[1]),Path(sys.argv[2]))
