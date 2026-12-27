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
    'fr:zone20': 20,
    zone30: 30,
    zone20: 20
}

/** Tags OSM portant une limite explicite, essayes dans cet ordre. */
const LIMIT_TAGS = ['maxspeed', 'maxspeed:type', 'source:maxspeed', 'zone:maxspeed', 'zone:traffic']

/** Tags de contexte essayes pour reconnaitre une zone urbaine. */
const CONTEXT_TAGS = ['zone:traffic', 'source:maxspeed', 'maxspeed:type', 'zone:maxspeed']

const SIDEWALKS = new Set(['yes', 'both', 'left', 'right', 'separate'])
const URBAN_ABUTTERS = new Set(['residential', 'retail', 'commercial'])

function cleaned(value) {
    return value === null || value === undefined ? '' : String(value).trim().toLowerCase()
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

/** Limite explicite lue dans les tags OSM, ou null si aucun tag ne la donne. */
export function explicitLimit(tags) {
    for (const key of LIMIT_TAGS) {
        const parsed = parseMaxspeed(tags[key])
        if (parsed !== null) return parsed
    }
    return null
}

/** Vrai si les tags indiquent une zone urbaine (agglomeration) sans valeur de limite. */
export function looksUrban(tags) {
    if (cleaned(tags.lit) === 'yes') return true
    if (SIDEWALKS.has(cleaned(tags.sidewalk))) return true
    if (URBAN_ABUTTERS.has(cleaned(tags.abutters))) return true
    for (const key of CONTEXT_TAGS) {
        const value = cleaned(tags[key])
        if (value.includes('urban') || value.includes('agglomeration')) return true
    }
    return false
}

/**
 * Limite deduite du code de la route francais quand aucun tag ne la donne : autoroute 130,
 * voirie locale urbaine 50 (indices urbains) ou rurale 80. Les autres classes restent
 * inconnues (sections a 90, voies privees, bretelles).
 */
export function inferLimit(highway, tags) {
    if (highway === 'motorway') return 130
    if (highway === 'residential' || highway === 'unclassified') return looksUrban(tags) ? 50 : 80
    return null
}

/**
 * Construit une route de tuile a partir des tags OSM et d un trace [[lat, lon], ...].
 * Retourne null si la route n a pas de limite exploitable.
 *
 * La limite explicite (maxspeed, maxspeed:type, source:maxspeed, zone:maxspeed,
 * zone:traffic) est preferee ; a defaut la route recoit une limite deduite (champ
 * `inferred`) ou est ignoree. `maxspeed:forward` / `maxspeed:backward` alimentent les
 * champs optionnels `fwd` / `bwd` (inverses si `oneway=-1` retourne le trace).
 */
export function roadFromTags(tags, points) {
    if (!tags || !Array.isArray(points) || points.length < 2) return null
    if (cleaned(tags.area) === 'yes') return null
    const highway = cleaned(tags.highway)
    if (!isDrivableHighway(highway)) return null

    const general = explicitLimit(tags) ?? (highway === 'living_street' ? 20 : null)
    const forward = parseMaxspeed(tags['maxspeed:forward'])
    const backward = parseMaxspeed(tags['maxspeed:backward'])
    let inferred = false
    let limit = general ?? forward ?? backward
    if (limit === null) {
        limit = inferLimit(highway, tags)
        if (limit === null) return null
        inferred = true
    }

    let oneway = parseOneway(tags.oneway)
    if (!oneway.oneway && cleaned(tags.junction) === 'roundabout') {
        oneway = { oneway: true, reverse: false }
    }

    const pts = points.map(([lat, lon]) => [Math.round(lat * 1e6) / 1e6, Math.round(lon * 1e6) / 1e6])
    if (oneway.reverse) pts.reverse()
    const road = { limit, oneway: oneway.oneway, pts }
    const fwd = oneway.reverse ? backward : forward
    const bwd = oneway.reverse ? forward : backward
    if (fwd !== null) road.fwd = fwd
    if (bwd !== null) road.bwd = bwd
    if (inferred) road.inferred = true
    return road
}