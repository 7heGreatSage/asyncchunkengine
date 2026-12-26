# AsyncChunkEngine (Minecraft 1.21.11 / Fabric)

A Fabric mod that isolates chunk geometry meshing and terrain noise evaluation onto dedicated daemon worker thread pools and feeds completed vertex buffers to the GPU asynchronously under a strict per-frame time budget.

## Architecture

1. **Isolated Worker Pools (`AsyncWorkerPool`)**
   - `asyncchunk-mesh-N`: Priority-queued `ThreadPoolExecutor` (`PriorityBlockingQueue`) ordered by urgency (player block edits first) and squared distance from the camera.
   - `asyncchunk-noise-N`: Dedicated terrain noise executor so heavy world generation never starves interactive chunk rebuilds.
2. **Thread-Local Allocator Reuse (`ThreadLocalAllocatorPool`)**
   - Each geometry worker owns a reusable `BlockBufferAllocatorStorage`, eliminating global allocator contention and off-heap GC churn.
3. **Decoupled Terrain Noise (`AsyncNoiseScheduler` + `NoiseChunkGeneratorMixin`)**
   - Routes `NoiseChunkGenerator.populateNoise(...)` onto `asyncchunk-noise-N` with chunk-keyed in-flight deduplication and reusable `NoiseScratchBuffers`.
4. **Epoch-Guarded Async GPU Uploads (`AsyncGpuUploader` + `StagingBufferPool`)**
   - Because OpenGL / Blaze3D device state is owned by the render thread, workers push immutable `PendingMeshUpload` payloads into lock-free priority/background queues.
   - `ChunkBuilder.upload()` drains staged vertex buffers on the render thread up to `gpuUploadBudgetMs` (default `2.5 ms` / frame) and `maxGpuUploadsPerFrame`, discarding superseded epochs cleanly without leaking off-heap memory.

## Configuration

Auto-generated at `config/asyncchunkengine.json`:

| Option | Default | Description |
| --- | --- | --- |
| `meshWorkerThreads` | `0` | `0` = auto (`clamp(2, 8, cores - 2)`) |
| `noiseWorkerThreads` | `0` | `0` = auto (`clamp(2, 6, cores / 2)`) |
| `maxQueuedMeshTasks` | `1024` | Backpressure cap on pending mesh builds |
| `maxQueuedNoiseTasks` | `512` | Backpressure cap on pending noise tasks |
| `gpuUploadBudgetMs` | `2.5` | Render-thread upload time budget per frame (ms) |
| `maxGpuUploadsPerFrame` | `24` | Hard cap on section uploads drained per frame |
| `prioritizePlayerEdits` | `true` | Drain player-facing edits before background chunks |
| `stagingBufferPoolSize` | `16` | Max pooled direct `ByteBuffer` staging slots |
| `enableAsyncNoise` | `true` | Offload `populateNoise` onto `asyncchunk-noise-*` |
| `logPeriodicStats` | `false` | Periodically write telemetry to game log |

## In-Game Commands

- `/asyncchunk stats` — Display live queue depths, average mesh/noise build times, GPU upload bandwidth, and budget yields.
- `/asyncchunk reload` — Reload `config/asyncchunkengine.json` and apply new GPU upload budgets live.

## Building

Requires **Java 21** and internet access to fetch Fabric / Minecraft 1.21.11 dependencies:

```bash
gradle build
```

Drop the compiled jar from `build/libs/asyncchunkengine-1.0.0.jar` into your `.minecraft/mods/` folder alongside Fabric Loader `>=0.18.1` and Fabric API (`0.141.7+1.21.11`).

## Notes on 1.21.11 Mappings

- Built against Yarn `1.21.11+build.4`, Fabric Loader `0.18.1`, Fabric Loom `1.14-SNAPSHOT`, and Fabric API `0.141.7+1.21.11`.
- Because `BuiltChunk.cancel()`/`delete()` and `ChunkBuilder.upload()` signatures can vary slightly across Yarn minor builds, verify mixin injection names against your target Loom decompiled sources if upgrading past `1.21.11+build.4`.
