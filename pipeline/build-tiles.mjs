#!/usr/bin/env node
/**
 * Construit l archive de tuiles OSM locales consommee par SpeedLimitWidget.
 *
 * Sources :
 *   --around lat,lon,rayonKm   interroge Overpass autour d un point
 *   --bbox minLon,minLat,maxLon,maxLat   interroge Overpass sur une emprise
 *   --input fichier            fichier local : JSON Overpass (out geom), .geojson ou .geojsonseq
 *
 * Sortie : archive ZIP (tuiles tile_<x>_<y>.json + manifest.json) a installer dans l application.
 */
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import { ZipWriter } from './lib/zip.mjs'
import { TileSpool } from './lib/spool.mjs'
import { buildTileJson, tilesForRoad } from './lib/tiles.mjs'
import { readGeoJsonFile, readGeoJsonSeqFile } from './lib/geojson.mjs'
import { DEFAULT_OVERPASS_URLS, expandAround, fetchRoads, roadsFromOverpass } from './lib/overpass.mjs'

function fail(message) {
    console.error(`Erreur : ${message}`)
    process.exit(1)
}

function parseArgs(argv) {
    const options = {
        input: null,
        bbox: null,
        around: null,
        out: path.join('dist', 'speedlimit-tiles.zip'),
        tilesDir: null,
        urls: DEFAULT_OVERPASS_URLS,
        cellDeg: 0.5,
        delayMs: 1500,
        quiet: false
    }
    for (let i = 0; i < argv.length; i++) {
        const arg = argv[i]
        const next = () => {
            const value = argv[++i]
            if (value === undefined) fail(`valeur manquante pour ${arg}`)
            return value
        }
        switch (arg) {
            case '--input': options.input = next(); break
            case '--bbox': options.bbox = parseNumberList(next(), 4, arg); break
            case '--around': options.around = parseNumberList(next(), 3, arg); break
            case '--out': options.out = next(); break
            case '--tiles-dir': options.tilesDir = next(); break
            case '--overpass': options.urls = next().split(',').map((u) => u.trim()).filter(Boolean); break
            case '--cell': options.cellDeg = Number(next()); break
            case '--delay': options.delayMs = Number(next()); break
            case '--quiet': options.quiet = true; break
            case '--help':
            case '-h':
                printUsage()
                process.exit(0)
                break
            default: fail(`argument inconnu : ${arg}`)
        }
    }
    const sources = [options.input, options.bbox, options.around].filter((v) => v !== null).length
    if (sources !== 1) fail('indiquer exactement une source : --input, --bbox ou --around')
    return options
}

function parseNumberList(text, count, arg) {
    const values = text.split(',').map((part) => Number(part.trim()))
    if (values.length !== count || values.some((value) => !Number.isFinite(value))) {
        fail(`${arg} attend ${count} nombres separes par des virgules (recu : ${text})`)
    }
    return values
}

function printUsage() {
    console.log(`Usage : node build-tiles.mjs [source] [options]

Sources (une seule) :
  --around lat,lon,rayonKm             routes autour d un point (Overpass)
  --bbox minLon,minLat,maxLon,maxLat   routes sur une emprise (Overpass)
  --input fichier                      JSON Overpass, .geojson ou .geojsonseq

Options :
  --out chemin.zip        archive produite (defaut : dist/speedlimit-tiles.zip)
  --tiles-dir dossier     conserve aussi les tuiles decompressees (inspection)
  --overpass url1,url2    serveurs Overpass (defaut : kumi.systems puis overpass-api.de)
  --cell degres           taille des cellules Overpass (defaut : 0.5)
  --delay ms              pause entre deux requetes Overpass (defaut : 1500)
  --quiet                 resume seulement
`)
}

function formatSize(bytes) {
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} Ko`
    return `${(bytes / (1024 * 1024)).toFixed(1)} Mio`
}

async function loadInputRoads(filePath, log) {
    const lower = filePath.toLowerCase()
    if (lower.endsWith('.geojsonseq') || lower.endsWith('.ndjson')) {
        return { roads: null, stream: true }
    }
    if (lower.endsWith('.geojson') || lower.endsWith('.json')) {
        const root = JSON.parse(fs.readFileSync(filePath, 'utf8'))
        if (Array.isArray(root.elements)) return { roads: roadsFromOverpass(root), stream: false }
        return { roads: readGeoJsonFile(filePath), stream: false }
    }
    fail(`format d entree non reconnu : ${filePath}`)
}

async function main() {
    const options = parseArgs(process.argv.slice(2))
    const log = options.quiet ? () => {} : (message) => console.log(message)
    fs.mkdirSync(path.dirname(path.resolve(options.out)), { recursive: true })
    const workDir = fs.mkdtempSync(path.join(os.tmpdir(), 'speedlimit-tiles-'))
    const spool = new TileSpool(path.join(workDir, 'spool'))
    const zip = new ZipWriter(options.out)
    let bbox = null
    let roadCount = 0

    try {
        const addRoad = (road) => {
            roadCount++
            for (const key of tilesForRoad(road.pts)) spool.append(key, road)
            if (roadCount % 5000 === 0) log(`  ${roadCount} routes traitees...`)
        }

        if (options.around) {
            const [lat, lon, radiusKm] = options.around
            bbox = expandAround(lat, lon, radiusKm)
            log(`Emprise : ${bbox.map((v) => v.toFixed(4)).join(', ')}`)
            const roads = await fetchRoads({ bbox, urls: options.urls, cellDeg: options.cellDeg, delayMs: options.delayMs, log })
            for (const road of roads) addRoad(road)
        } else if (options.bbox) {
            bbox = options.bbox
            log(`Emprise : ${bbox.map((v) => v.toFixed(4)).join(', ')}`)
            const roads = await fetchRoads({ bbox, urls: options.urls, cellDeg: options.cellDeg, delayMs: options.delayMs, log })
            for (const road of roads) addRoad(road)
        } else {
            const lower = options.input.toLowerCase()
            if (lower.endsWith('.geojsonseq') || lower.endsWith('.ndjson')) {
                log(`Lecture de ${options.input}`)
                await readGeoJsonSeqFile(options.input, addRoad)
            } else {
                log(`Lecture de ${options.input}`)
                const loaded = await loadInputRoads(options.input, log)
                for (const road of loaded.roads) addRoad(road)
            }
        }
        spool.close()

        if (roadCount === 0) throw new Error('aucune route avec limite de vitesse trouvee dans la source')

        const keys = spool.keys().sort((a, b) => {
            const [ax, ay] = a.split('_').map(Number)
            const [bx, by] = b.split('_').map(Number)
            return ay - by || ax - bx
        })
        if (options.tilesDir) fs.mkdirSync(options.tilesDir, { recursive: true })
        for (const key of keys) {
            const json = buildTileJson(spool.read(key))
            if (options.tilesDir) {
                fs.writeFileSync(path.join(options.tilesDir, `tile_${key}.json`), json, 'utf8')
            }
            zip.addFile(`tile_${key}.json`, json)
        }
        const manifest = {
            v: 1,
            generatedAt: new Date().toISOString(),
            tileCount: keys.length,
            roadCount,
            bbox: bbox ? bbox.map((v) => Number(v.toFixed(5))) : null,
            source: '(c) les contributeurs d OpenStreetMap (ODbL)',
            generator: 'SpeedLimitWidget pipeline 1.0.0'
        }
        zip.addFile('manifest.json', JSON.stringify(manifest, null, 2) + '\n')
        zip.close()
        const size = fs.statSync(options.out).size
        console.log(`Routes : ${roadCount}`)
        console.log(`Tuiles : ${keys.length}`)
        console.log(`Archive : ${options.out} (${formatSize(size)})`)
    } catch (error) {
        try { zip.abort() } catch (_) { /* rien a faire */ }
        fs.rmSync(options.out, { force: true })
        try { spool.close() } catch (_) { /* rien a faire */ }
        fail(error && error.message ? error.message : String(error))
    } finally {
        fs.rmSync(workDir, { recursive: true, force: true })
    }
}

main()