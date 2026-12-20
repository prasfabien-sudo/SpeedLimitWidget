# Pipeline de tuiles OSM

Construit une archive `speedlimit-tiles.zip` de tuiles OSM (outil de developpement et de
test : l application telecharge directement les tuiles autour de la position via Overpass
et n importe plus d archive). Node.js 22 ou plus, aucune dependance npm. Les donnees
proviennent d OpenStreetMap (licence ODbL).

## Format produit

- `tile_<x>_<y>.json` : grille de 0,05 degre (`x = floor(lon / 0,05)`, `y = floor(lat / 0,05)`),
  contenu `{"v":1,"roads":[{"limit":50,"oneway":false,"pts":[[lat,lon],...]}]}`.
- `manifest.json` : version, date de generation, nombre de tuiles et de routes, emprise,
  attribution ODbL.

Seules les routes praticables par une voiture avec une limite explicite dans OSM sont
retenues (plus `living_street` sans `maxspeed`, traitee a 20 km/h). Aucune limite n est
inventee : hors de ces routes l application indique « Limite inconnue ».

## Utilisation

Depuis la racine du depot :

```powershell
# Autour d un point (rayon en km) - pratique pour une zone de deplacement
node pipeline/build-tiles.mjs --around 48.8566,2.3522,15 --out dist\speedlimit-tiles.zip

# Sur une emprise (minLon,minLat,maxLon,maxLat)
node pipeline/build-tiles.mjs --bbox 2.25,48.80,2.45,48.90 --out dist\speedlimit-tiles.zip

# Depuis un fichier local (JSON Overpass, .geojson ou .geojsonseq)
node pipeline/build-tiles.mjs --input roads.geojsonseq --out dist\speedlimit-tiles.zip

# Conserver aussi les tuiles decompressees pour inspection
node pipeline/build-tiles.mjs --around 48.8566,2.3522,2 --out dist\tiles.zip --tiles-dir dist\tiles
```

Options : `--overpass url1,url2` (serveurs Overpass, par defaut kumi.systems puis
overpass-api.de), `--cell degres` (taille des cellules, 0,5 par defaut, decoupage recursif en
cas d echec), `--delay ms` (pause entre requetes, 1500 par defaut), `--quiet`.

Compte Overpass : une emprise de 0,5 degre correspond a une requete ; les emprises plus
vastes sont decoupees en cellules successives avec une pause entre chaque.

## Tests

```powershell
cd pipeline
node --test test/
```

## Reconstruction mensuelle (GitHub Actions)

`.github/workflows/data.yml` reconstruit l archive le 2 de chaque mois et la publie dans
les Releases du depot (tag `data-AAAA-MM`). Il telecharge l extrait Geofabrik France,
selectionne les routes avec `osmium tags-filter`, les exporte en `geojsonseq` puis appelle
`node pipeline/build-tiles.mjs --input`. Le meme chemin `--input` peut etre execute a la
main sur un extrait local.