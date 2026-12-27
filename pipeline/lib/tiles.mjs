import { TILE_SIZE_DEG } from './speed-limits.mjs'

export { TILE_SIZE_DEG }

/** Cle de la tuile contenant le point, avec la meme formule que l application. */
export function tileKeyFor(lat, lon) {
    const tileX = Math.floor(lon / TILE_SIZE_DEG)
    const tileY = Math.floor(lat / TILE_SIZE_DEG)
    return `${tileX}_${tileY}`
}

export function tileBounds(key) {
    const [x, y] = key.split('_').map(Number)
    return {
        minLon: x * TILE_SIZE_DEG,
        minLat: y * TILE_SIZE_DEG,
        maxLon: (x + 1) * TILE_SIZE_DEG,
        maxLat: (y + 1) * TILE_SIZE_DEG
    }
}

/**
 * Tuiles touchees par une route : tuiles des sommets et echantillonnage des segments
 * pour couvrir les tuiles traversees sans sommet interieur.
 */
export function tilesForRoad(points) {
    const keys = new Set()
    for (let i = 0; i < points.length; i++) {
        const [lat, lon] = points[i]
        keys.add(tileKeyFor(lat, lon))
        if (i === 0) continue
        const [prevLat, prevLon] = points[i - 1]
        const span = Math.max(Math.abs(lat - prevLat), Math.abs(lon - prevLon))
        const steps = Math.max(1, Math.ceil(span / TILE_SIZE_DEG))
        for (let s = 1; s < steps; s++) {
            const t = s / steps
            keys.add(tileKeyFor(prevLat + (lat - prevLat) * t, prevLon + (lon - prevLon) * t))
        }
    }
    return keys
}

/** Assemble le contenu JSON d une tuile a partir des routes stockees une par ligne. */
export function buildTileJson(ndjsonContent) {
    const lines = ndjsonContent.split('\n').filter((line) => line.length > 0)
    return `{"v":2,"roads":[${lines.join(',')}]}`
}