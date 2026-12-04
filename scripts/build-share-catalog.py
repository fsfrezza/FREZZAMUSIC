#!/usr/bin/env python3
"""Refresh public presentation metadata. Generate presentation metadata and individual browser preview descriptors."""
import argparse,base64,hashlib,html,json,re,urllib.request,concurrent.futures
from pathlib import Path
ROOTS={'solasias':'1T0WhRmxjXus3UVdOZJmibRzZxY3kFnbO','thefrezza':'1gNH6BxQDFt9AH64yNeXLY6wQODJiVcqN'}
def code(artist,kind,id):
 return ('s' if artist=='solasias' else 'f')+('a' if kind=='album' else 't')+base64.urlsafe_b64encode(hashlib.sha256(f'{artist}|{kind}|{id}'.encode()).digest()[:12]).decode().rstrip('=')
def listing(id):
 u=f'https://drive.google.com/embeddedfolderview?id={id}&hl=pt-BR'
 s=urllib.request.urlopen(u,timeout=30).read().decode()
 if 'flip-entries' not in s: raise ValueError('Public listing unavailable')
 rows=re.split(r'<div class="flip-entry"',s)[1:]
 if len(rows)>=100: raise ValueError('Unconfirmed complete listing')
 out=[]
 for row in rows:
  mid=re.search(r'id="entry-([A-Za-z0-9_-]+)"',row);name=re.search(r'<div class="flip-entry-title">(.*?)</div>',row,re.S)
  if not mid or not name: raise ValueError('Invalid listing entry')
  out.append((mid[1],html.unescape(re.sub('<[^>]+>','',name[1])),'https://drive.google.com/drive/folders/' in row))
 return out
def folder_date(name):
 match=re.match(r'^\s*([0-9]{8})\s*[-–—]\s+\S',name)
 if match:
  from datetime import datetime
  try: return datetime.strptime(match[1],'%Y%m%d').date().isoformat()
  except ValueError: pass
 return None
def track_number(name):
 m=re.match(r'^\s*(\d+)',name)
 return int(m[1]) if m else float('inf')
def title(name):return re.sub(r'^\s*\d+\s*(?:[-.–—]\s*|\s+)','',name).strip()
def album_job(job, list_folder=listing):
 artist,folder,name=job
 files=list_folder(folder)
 audio_files=image_files=files
 def child(label):
  ids=[id for id,n,isfolder in files if isfolder and n.strip().casefold()==label]
  if len(ids)>1 or (artist=='thefrezza' and not ids):
   raise ValueError(f'{name}: expected one {label} folder')
  return list_folder(ids[0]) if ids else []
 audio_files=list(dict.fromkeys(files + child('mp3')))
 image_files=list(dict.fromkeys(files + child('imagens')))
 tracks=sorted([(id,n) for id,n,isfolder in audio_files if not isfolder and n.lower().endswith('.mp3')],key=lambda x:(track_number(x[1]),x[1].casefold()))
 if artist=='thefrezza' and not tracks: raise ValueError(f'{name}: no MP3 files')
 images=[(id,n) for id,n,isfolder in image_files if not isfolder and n.lower().endswith(('.png','.jpg','.jpeg','.webp'))]
 candidates=[x for x in images if x[1].lower().endswith('.png')] or images
 cover=next((id for id,n in images if re.search(r'\s[-–—]\scapa\.[^.]+$',n,re.I)),None)
 cover=cover or next((id for id,n in candidates if any(x in n.lower() for x in ['cover','capa','front'])),candidates[0][0] if candidates else None)
 data={'artist':artist,'album':title(name),'cover':f'https://drive.google.com/uc?export=download&id={cover}' if cover else None}
 preview_dir=Path(__file__).resolve().parents[1]/'web/listen';preview_dir.mkdir(exist_ok=True)
 for kind,target,track in [('album',folder,tracks[0] if tracks else None)]+[('track',tid,(tid,n)) for tid,n in tracks]:
  if track:
   descriptor={'title':re.sub(r'(?i)\.mp3$','',title(track[1])),'src':'https://drive.usercontent.google.com/download?export=download&id='+track[0]}
   dest=preview_dir/(code(artist,kind,target)+'.json');temp=dest.with_suffix('.tmp');temp.write_text(json.dumps(descriptor,ensure_ascii=False));temp.replace(dest)
 entries=[('album',folder,title(name))]+[('track',id,re.sub(r'(?i)\.mp3$','',title(n))) for id,n in tracks]
 result={code(artist,kind,id):dict(data,kind=kind,identity=hashlib.sha256(f'{artist}|{kind}|{id}'.encode()).hexdigest(),title=t) for kind,id,t in entries}
 if artist=='thefrezza':
  result[code(artist,'album',folder)]['order']=track_number(name)
 date=folder_date(name)
 if date:
  result[code(artist,'album',folder)]['releaseDate']=date
 return result
if __name__=='__main__':
 parser=argparse.ArgumentParser(description=__doc__)
 parser.add_argument('--frezza-inventory',type=Path,help='Use a verified Drive inventory JSON for an offline refresh of theFrezza only.')
 args=parser.parse_args()
 list_folder=listing
 roots=ROOTS
 if args.frezza_inventory:
  albums=json.loads(args.frezza_inventory.read_text(encoding='utf-8'))
  root=ROOTS['thefrezza']
  entries={root:[(a['id'],a['name'],True) for a in albums]}
  for a in albums:
   entries[a['id']]=[(f['id'],name,True) for name,f in a['folders'].items()]
   for f in a['folders'].values():
    entries[f['id']]=[(x['id'],x['name'],x['folder']) for x in f['files']]
  list_folder=entries.__getitem__
  roots={'thefrezza':root}
 path=Path(__file__).resolve().parents[1]/'web/catalog.json'
 catalog=json.loads(path.read_text()) if path.exists() else {}
 # Migrate old snapshots without retaining raw audio or folder identifiers.
 for entry in catalog.values():
  if entry.get('artist')=='thefrezza' and entry.get('kind')=='album':
   entry.pop('order',None)
  if 'id' in entry:
   entry['identity']=hashlib.sha256((entry['artist']+'|'+entry['kind']+'|'+entry.pop('id')).encode()).hexdigest()
 jobs=[(artist,id,name) for artist,root in roots.items() for id,name,isfolder in list_folder(root) if isfolder and (artist!='thefrezza' or re.match(r'^\s*\d+\s*[-–—]',name))]
 with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
  for entries in pool.map(lambda job:album_job(job,list_folder),jobs):
   for key,entry in entries.items():
    if key in catalog and any(catalog[key][f]!=entry[f] for f in ['artist','kind','identity']): raise ValueError('Short code collision')
    catalog[key]=entry
 temp=path.with_suffix('.tmp');temp.write_text(json.dumps(catalog,ensure_ascii=False,sort_keys=True,separators=(',',':')));temp.replace(path)
 print(f'Share catalog: {len(catalog)} entries (old codes retained).')
