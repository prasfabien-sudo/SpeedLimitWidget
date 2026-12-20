import fs from 'node:fs'
import readline from 'node:readline'
import { roadFromTags } from './speed-limits.mjs'

/** Construit une route a partir d une feature GeoJSON (LineString ou MultiLineString). */
export function roadsFromFeature(feature) {
    if (!feature || feature.type !== 'Feature') return []
    const geometry = feature.geometry
    if (!geometry) return []
    const tags = feature.properties || {}
    const lines = []
    if (geometry.type === 'LineString') {
        lines.push(geometry.coordinates || [])
    } else if (geometry.type === 'MultiLineString') {
        for (const line of geometry.coordinates || []) lines.push(line)
    }
    const roads = []
    for (const line of lines) {
        // GeoJSON : [lon, lat] ; les tuiles attendent [lat, lon].
        const points = line
            .filter((coord) => Array.isArray(coord) && coord.length >= 2)
            .map(([lon, lat]) => [lat, lon])
        const road = roadFromTags(tags, points)
        if (road) roads.push(road)
    }
    return roads
}

/** Extrait les routes d une FeatureCollection GeoJSON deja analysee. */
export function roadsFromGeoJson(root) {
    const features = root.type === 'FeatureCollection'
        ? (root.features || [])
        : (root.type === 'Feature' ? [root] : [])
    const roads = []
    for (const feature of features) roads.push(...roadsFromFeature(feature))
    return roads
}

/** Lit un fichier GeoJSON classique. */
export function readGeoJsonFile(filePath) {
    return roadsFromGeoJson(JSON.parse(fs.readFileSync(filePath, 'utf8')))
}

/** Lit un fichier GeoJSON Seq (une feature par ligne), en flux. */
export async function readGeoJsonSeqFile(filePath, onRoad) {
    const input = fs.createReadStream(filePath, 'utf8')
    const lines = readline.createInterface({ input, crlfDelay: Infinity })
    let count = 0
    for await (const rawLine of lines) {
        const line = rawLine.trim()
        if (!line) continue
        for (const road of roadsFromFeature(JSON.parse(line))) {
            onRoad(road)
            count++
        }
    }
    return count
}