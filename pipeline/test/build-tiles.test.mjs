import test from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import { execFileSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import { readZipEntries } from './helpers.mjs'

const here = path.dirname(fileURLToPath(import.meta.url))
const pipelineDir = path.resolve(here, '..')
const cli = path.join(pipelineDir, 'build-tiles.mjs')

const FIXTURE_LINES = [
    JSON.stringify({
        type: 'Feature',
        geometry: { type: 'LineString', coordinates: [[2.3522, 48.8566], [2.3532, 48.8566]] },
        properties: { highway: 'residential', maxspeed: '50' }
    }),
    JSON.stringify({
        type: 'Feature',
        geometry: { type: 'LineString', coordinates: [[2.3540, 48.8570], [2.3550, 48.8570]] },
        properties: { highway: 'residential' }
    }),
    JSON.stringify({
        type: 'Feature',
        geometry: { type: 'LineString', coordinates: [[2.3560, 48.8580], [2.3570, 48.8580]] },
        properties: { highway: 'living_street' }
    }),
    JSON.stringify({
        type: 'Feature',
        geometry: { type: 'LineString', coordinates: [[2.3580, 48.8590], [2.3590, 48.8590]] },
        properties: { highway: 'residential', maxspeed: '30', oneway: '-1' }
    })
]

function runCli(args) {
    return execFileSync(process.execPath, [cli, ...args], { cwd: pipelineDir, encoding: 'utf8' })
}

test('le pipeline transforme un geojsonseq en archive de tuiles', () => {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'slw-build-'))
    const input = path.join(dir, 'roads.geojsonseq')
    fs.writeFileSync(input, FIXTURE_LINES.join('\n') + '\n', 'utf8')
    const out = path.join(dir, 'nested', 'tiles.zip')
    const tilesDir = path.join(dir, 'tiles')

    const output = runCli(['--input', input, '--out', out, '--tiles-dir', tilesDir])
    assert.match(output, /Routes : 4/)
    assert.match(output, /Tuiles : 1/)

    const entries = readZipEntries(out)
    assert.ok(entries.has('tile_47_977.json'))
    assert.ok(entries.has('manifest.json'))
    const manifest = JSON.parse(entries.get('manifest.json'))
    assert.equal(manifest.v, 1)
    assert.equal(manifest.tileCount, 1)
    assert.equal(manifest.roadCount, 4)
    assert.match(manifest.generatedAt, /^\d{4}-\d{2}-\d{2}T/)

    const tile = JSON.parse(entries.get('tile_47_977.json'))
    assert.equal(tile.v, 2)
    assert.equal(tile.roads.length, 4)
    const limits = tile.roads.map((road) => road.limit).sort((a, b) => a - b)
    assert.deepEqual(limits, [20, 30, 50, 80])
    const inferred = tile.roads.find((road) => road.limit === 80)
    assert.equal(inferred.inferred, true)
    const reversed = tile.roads.find((road) => road.limit === 30)
    assert.equal(reversed.oneway, true)
    assert.deepEqual(reversed.pts[0], [48.859, 2.359])
    assert.ok(fs.existsSync(path.join(tilesDir, 'tile_47_977.json')))
    fs.rmSync(dir, { recursive: true, force: true })
})

test('le pipeline lit aussi un JSON Overpass local', () => {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'slw-build-'))
    const input = path.join(dir, 'overpass.json')
    const data = {
        version: 0.6,
        elements: [
            {
                type: 'way',
                id: 1,
                geometry: [{ lat: 48.8566, lon: 2.3522 }, { lat: 48.8566, lon: 2.3532 }],
                tags: { highway: 'primary', maxspeed: '70' }
            },
            {
                type: 'node',
                id: 2,
                lat: 48.8566,
                lon: 2.3522
            }
        ]
    }
    fs.writeFileSync(input, JSON.stringify(data), 'utf8')
    const out = path.join(dir, 'tiles.zip')

    const output = runCli(['--input', input, '--out', out])
    assert.match(output, /Routes : 1/)
    const entries = readZipEntries(out)
    const tile = JSON.parse(entries.get('tile_47_977.json'))
    assert.equal(tile.roads.length, 1)
    assert.equal(tile.roads[0].limit, 70)
    fs.rmSync(dir, { recursive: true, force: true })
})

test('le pipeline echoue proprement sans route exploitable', () => {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'slw-build-'))
    const input = path.join(dir, 'empty.geojsonseq')
    fs.writeFileSync(input, '', 'utf8')
    const out = path.join(dir, 'tiles.zip')
    assert.throws(() => runCli(['--input', input, '--out', out]), (error) => {
        return error.status === 1
    })
    assert.equal(fs.existsSync(out), false)
    fs.rmSync(dir, { recursive: true, force: true })
})