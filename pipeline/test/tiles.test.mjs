import test from 'node:test'
import assert from 'node:assert/strict'
import { buildTileJson, tileBounds, tileKeyFor, tilesForRoad } from '../lib/tiles.mjs'

test('tileKeyFor suit la grille de 0,05 degre', () => {
    assert.equal(tileKeyFor(48.8566, 2.3522), '47_977')
    assert.equal(tileKeyFor(0, 0), '0_0')
    assert.equal(tileKeyFor(-1.2, -1.2), '-24_-24')
})

test('tileBounds encadre la tuile', () => {
    const bounds = tileBounds('47_977')
    assert.ok(Math.abs(bounds.minLon - 2.35) < 1e-9)
    assert.ok(Math.abs(bounds.minLat - 48.85) < 1e-9)
    assert.ok(Math.abs(bounds.maxLon - 2.40) < 1e-9)
    assert.ok(Math.abs(bounds.maxLat - 48.90) < 1e-9)
})

test('tilesForRoad couvre les tuiles traversees', () => {
    const keys = tilesForRoad([[48.8499, 2.3499], [48.8501, 2.3501]])
    assert.ok(keys.has('46_976'))
    assert.ok(keys.has('47_977'))
    assert.ok(keys.size >= 2)
})

test('buildTileJson assemble les routes au format attendu par l application', () => {
    const json = buildTileJson('{"limit":50,"oneway":false,"pts":[[48.85,2.35],[48.86,2.35]]}\n{"limit":30,"oneway":true,"pts":[[48.85,2.36],[48.85,2.37]]}\n')
    const parsed = JSON.parse(json)
    assert.equal(parsed.v, 1)
    assert.equal(parsed.roads.length, 2)
    assert.equal(parsed.roads[0].limit, 50)
    assert.equal(parsed.roads[1].oneway, true)
})