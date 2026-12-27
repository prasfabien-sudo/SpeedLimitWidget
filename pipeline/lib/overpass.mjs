import { roadFromTags } from './speed-limits.mjs'

export const DEFAULT_OVERPASS_URLS = [
    'https://overpass.openstreetmap.fr/api/interpreter',
    'https://overpass-api.de/api/interpreter',
    'https://overpass.kumi.systems/api/interpreter',
    'https://maps.mail.ru/osm/tools/overpass/api/interpreter'
]

function buildQuery([minLon, minLat, maxLon, maxLat]) {
    const bbox = `${minLat},${minLon},${maxLat},${maxLon}`
    return `[out:json][timeout:180];\n(\n` +
        `  way["highway"]["maxspeed"](${bbox});\n` +
        `  way["highway"]["maxspeed:forward"](${bbox});\n` +
        `  way["highway"]["maxspeed:backward"](${bbox});\n` +
        `  way["highway"]["maxspeed:type"](${bbox});\n` +
        `  way["highway"]["source:maxspeed"](${bbox});\n` +
        `  way["highway"]["zone:maxspeed"](${bbox});\n` +
        `  way["highway"]["zone:traffic"](${bbox});\n` +
        `  way["highway"="living_street"](${bbox});\n` +
        `  way["highway"="residential"](${bbox});\n` +
        `  way["highway"="unclassified"](${bbox});\n` +
        `  way["highway"="motorway"](${bbox});\n` +
        `);\nout geom;`
}

export function expandAround(lat, lon, radiusKm) {
    const dLat = radiusKm / 111.32
    const dLon = radiusKm / (111.32 * Math.max(0.1, Math.cos(lat * Math.PI / 180)))
    return [lon - dLon, lat - dLat, lon + dLon, lat + dLat]
}

export function splitBbox(bbox, cellDeg) {
    const [minLon, minLat, maxLon, maxLat] = bbox
    const cells = []
    const stepsLon = Math.max(1, Math.ceil((maxLon - minLon) / cellDeg))
    const stepsLat = Math.max(1, Math.ceil((maxLat - minLat) / cellDeg))
    for (let ix = 0; ix < stepsLon; ix++) {
        const west = minLon + (maxLon - minLon) * ix / stepsLon
        const east = minLon + (maxLon - minLon) * (ix + 1) / stepsLon
        for (let iy = 0; iy < stepsLat; iy++) {
            const south = minLat + (maxLat - minLat) * iy / stepsLat
            const north = minLat + (maxLat - minLat) * (iy + 1) / stepsLat
            cells.push([west, south, east, north])
        }
    }
    return cells
}

function splitInFour([minLon, minLat, maxLon, maxLat]) {
    const midLon = (minLon + maxLon) / 2
    const midLat = (minLat + maxLat) / 2
    return [
        [minLon, minLat, midLon, midLat],
        [midLon, minLat, maxLon, midLat],
        [minLon, midLat, midLon, maxLat],
        [midLon, midLat, maxLon, maxLat]
    ]
}

/**
 * Interroge les miroirs l un apres l autre. Une reponse non JSON (page d erreur OSM3S,
 * portail) ou une remarque d erreur fait passer au miroir suivant. L erreur finale porte
 * un drapeau splittable lorsque seul un decoupage de l emprise peut aider.
 */
async function requestOverpass(urls, query) {
    let lastError = null
    let splittable = false
    for (const url of urls) {
        try {
            const response = await fetch(url, {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/x-www-form-urlencoded',
                    'Accept': 'application/json',
                    'User-Agent': 'SpeedLimitWidget-Pipeline/1.0 (tuiles hors-ligne)'
                },
                body: 'data=' + encodeURIComponent(query),
                signal: AbortSignal.timeout(240000)
            })
            const text = await response.text()
            if (!response.ok) {
                const lowered = text.toLowerCase()
                if (lowered.includes('timed out') || lowered.includes('out of memory')) splittable = true
                lastError = new Error(`HTTP ${response.status}`)
                continue
            }
            if (!text.trimStart().startsWith('{')) {
                const lowered = text.toLowerCase()
                if (lowered.includes('timed out') || lowered.includes('out of memory')) splittable = true
                lastError = new Error('reponse non JSON')
                continue
            }
            const data = JSON.parse(text)
            const remark = String(data.remark || '').toLowerCase()
            if (remark.includes('timed out') || remark.includes('out of memory')) {
                splittable = true
                lastError = new Error(data.remark)
                continue
            }
            if (remark.includes('error')) {
                lastError = new Error(data.remark)
                continue
            }
            return data
        } catch (error) {
            lastError = error
        }
    }
    const error = lastError || new Error('Aucun serveur Overpass disponible')
    error.splittable = splittable
    throw error
}

/** Extrait les routes des elements Overpass (out geom). */
export function roadsFromOverpass(root) {
    const roads = []
    for (const element of root.elements || []) {
        if (element.type !== 'way') continue
        const geometry = Array.isArray(element.geometry) ? element.geometry : []
        const points = geometry
            .filter((point) => point && typeof point.lat === 'number' && typeof point.lon === 'number')
            .map((point) => [point.lat, point.lon])
        const road = roadFromTags(element.tags || {}, points)
        if (road) roads.push(road)
    }
    return roads
}

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

async function fetchCell(bbox, options, depth) {
    try {
        const data = await requestOverpass(options.urls, buildQuery(bbox))
        return roadsFromOverpass(data)
    } catch (error) {
        const width = bbox[2] - bbox[0]
        const height = bbox[3] - bbox[1]
        const canSplit = error.splittable === true && Math.max(width, height) > options.minCellDeg * 1.05 && depth < 8
        if (!canSplit) throw error
        options.log(`  cellule en echec (${error.message}), decoupage en 4`)
        await sleep(options.delayMs)
        const roads = []
        for (const half of splitInFour(bbox)) {
            roads.push(...await fetchCell(half, options, depth + 1))
        }
        return roads
    }
}

/**
 * Interroge Overpass sur une emprise, par cellules avec decoupage recursif en cas de depassement de delai ou de memoire.
 * Retourne la liste des routes trouvees.
 */
export async function fetchRoads({
    bbox,
    urls = DEFAULT_OVERPASS_URLS,
    cellDeg = 0.5,
    minCellDeg = 0.05,
    delayMs = 1500,
    log = () => {}
}) {
    const cells = splitBbox(bbox, cellDeg)
    const roads = []
    log(`Interrogation d Overpass : ${cells.length} cellule(s) a traiter`)
    const options = { urls, minCellDeg, delayMs, log }
    for (let index = 0; index < cells.length; index++) {
        const cell = cells[index]
        log(`  cellule ${index + 1}/${cells.length} : ${cell.map((v) => v.toFixed(3)).join(', ')}`)
        roads.push(...await fetchCell(cell, options, 0))
        if (index < cells.length - 1) await sleep(delayMs)
    }
    return roads
}