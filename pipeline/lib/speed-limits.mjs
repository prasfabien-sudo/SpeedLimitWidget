/** Taille de la grille des tuiles, identique a TileLimitProvider.TILE_SIZE_DEG cote application. */
export const TILE_SIZE_DEG = 0.05

/** Types de routes praticables par une voiture, seuls retenus dans les tuiles. */
const DRIVABLE_HIGHWAYS = new Set([
    'motorway', 'motorway_link', 'trunk', 'trunk_link', 'primary', 'primary_link',
    'secondary', 'secondary_link', 'tertiary', 'tertiary_link',
    'unclassified', 'residential', 'living_street', 'service', 'road'
])

/** Codes OSM et francais de limitation sans valeur numerique directe. */
const MAXSPEED_CODES = {
    walk: 20,
    'fr:urban': 50,
    'fr:agglomeration': 50,
    'fr:rural': 80,
    'fr:hors_agglomeration': 80,
    'fr:motorway': 130,
    'fr:zone30': 30,
    zone30: 30
}

function validLimit(value) {
    return Number.isFinite(value) && value >= 5 && value <= 200 ? Math.round(value) : null
}

/**
 * Convertit une valeur OSM de maxspeed en km/h. Retourne null si la valeur est absente,
 * conditionnelle ou non exploitable (aucune valeur par defaut n est inventee).
 */
export function parseMaxspeed(value) {
    if (value === null || value === undefined) return null
    const raw = String(value).trim().toLowerCase().replace(/\s+/g, ' ')
    if (!raw) return null
    if (Object.prototype.hasOwnProperty.call(MAXSPEED_CODES, raw)) return MAXSPEED_CODES[raw]

    const mph = /^(\d{1,3}(?:\.\d+)?) mph$/.exec(raw)
    if (mph) return validLimit(Number(mph[1]) * 1.609344)

    const kmh = /^(\d{1,3}(?:\.\d+)?)(?: km\/h| kmh| kph)?$/.exec(raw)
    if (kmh) return validLimit(Number(kmh[1]))

    // Codes numeriques : 30, FR:30, FR:zone30, zone30, zone:30.
    const coded = /^(?:[a-z]{2}:)?(?:zone[:_]?)?(\d{1,3})$/.exec(raw)
    if (coded) return validLimit(Number(coded[1]))

    return null
}

/** Sens unique : retourne le sens de circulation et l eventuel sens inverse du trace. */
export function parseOneway(value) {
    if (value === null || value === undefined) return { oneway: false, reverse: false }
    const raw = String(value).trim().toLowerCase()
    if (raw === '-1' || raw === 'reverse') return { oneway: true, reverse: true }
    if (raw === 'yes' || raw === 'true' || raw === '1') return { oneway: true, reverse: false }
    return { oneway: false, reverse: false }
}

export function isDrivableHighway(highway) {
    return DRIVABLE_HIGHWAYS.has(String(highway || '').trim().toLowerCase())
}

/**
 * Construit une route de tuile a partir des tags OSM et d un trace [[lat, lon], ...].
 * Retourne null si la route n a pas de limite exploitable.
 */
export function roadFromTags(tags, points) {
    if (!tags || !Array.isArray(points) || points.length < 2) return null
    if (String(tags.area || '').trim().toLowerCase() === 'yes') return null
    const highway = String(tags.highway || '').trim().toLowerCase()
    if (!isDrivableHighway(highway)) return null

    let limit = parseMaxspeed(tags.maxspeed)
    if (limit === null && highway === 'living_street') limit = 20
    if (limit === null) return null

    let oneway = parseOneway(tags.oneway)
    if (!oneway.oneway && String(tags.junction || '').trim().toLowerCase() === 'roundabout') {
        oneway = { oneway: true, reverse: false }
    }

    const pts = points.map(([lat, lon]) => [Math.round(lat * 1e6) / 1e6, Math.round(lon * 1e6) / 1e6])
    if (oneway.reverse) pts.reverse()
    return { limit, oneway: oneway.oneway, pts }
}