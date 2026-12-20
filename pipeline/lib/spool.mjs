import fs from 'node:fs'
import path from 'node:path'

/**
 * Stockage temporaire des routes par tuile, sur disque, avec un nombre borne de
 * descripteurs ouverts (les moins recemment utilises sont fermes puis rouverts en ajout).
 */
export class TileSpool {
    constructor(dir, maxOpenFiles = 64) {
        this.dir = dir
        this.maxOpenFiles = maxOpenFiles
        this.handles = new Map()
        this.counts = new Map()
        fs.rmSync(dir, { recursive: true, force: true })
        fs.mkdirSync(dir, { recursive: true })
    }

    append(key, road) {
        let fd = this.handles.get(key)
        if (fd === undefined) {
            if (this.handles.size >= this.maxOpenFiles) {
                const oldestKey = this.handles.keys().next().value
                fs.closeSync(this.handles.get(oldestKey))
                this.handles.delete(oldestKey)
            }
            fd = fs.openSync(this.filePath(key), 'a')
        } else {
            this.handles.delete(key)
        }
        fs.writeSync(fd, JSON.stringify(road) + '\n')
        this.handles.set(key, fd)
        this.counts.set(key, (this.counts.get(key) || 0) + 1)
    }

    keys() {
        return [...this.counts.keys()].sort()
    }

    countFor(key) {
        return this.counts.get(key) || 0
    }

    read(key) {
        return fs.readFileSync(this.filePath(key), 'utf8')
    }

    filePath(key) {
        return path.join(this.dir, `${key}.ndjson`)
    }

    close() {
        for (const fd of this.handles.values()) fs.closeSync(fd)
        this.handles.clear()
    }
}