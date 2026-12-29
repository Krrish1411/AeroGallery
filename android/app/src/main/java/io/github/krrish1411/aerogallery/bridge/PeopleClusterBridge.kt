package io.github.krrish1411.aerogallery.bridge

import uniffi.aero_gallery_core.ClusterAssignment
import uniffi.aero_gallery_core.EmbeddingItem
import uniffi.aero_gallery_core.clusterFaceEmbeddings
import kotlin.math.sqrt

data class FaceEmbeddingRecord(
    val id: Long,
    val vector: List<Float>,
)

data class FaceClusterResult(
    val id: Long,
    val clusterId: Int,
)

/**
 * Wraps Rust cosine-distance DBSCAN (`cluster_face_embeddings`) via UniFFI,
 * with a matching pure-Kotlin fallback when native `.so` is absent.
 */
object PeopleClusterBridge {

    fun clusterEmbeddings(
        records: List<FaceEmbeddingRecord>,
        epsilon: Float = 0.28f,
        minPoints: Int = 2,
    ): List<FaceClusterResult> {
        if (records.isEmpty()) return emptyList()
        if (AeroRustBridge.isNativeCoreLoaded()) {
            runCatching {
                val ffiItems = records.map { EmbeddingItem(id = it.id, vector = it.vector) }
                val assigned: List<ClusterAssignment> = clusterFaceEmbeddings(
                    items = ffiItems,
                    epsilon = epsilon,
                    minPoints = minPoints.coerceAtLeast(1).toUInt(),
                )
                return assigned.map { FaceClusterResult(it.id, it.clusterId) }
            }
        }
        return clusterFallbackKotlin(records, epsilon, minPoints.coerceAtLeast(1))
    }

    private fun clusterFallbackKotlin(
        records: List<FaceEmbeddingRecord>,
        epsilon: Float,
        minPoints: Int,
    ): List<FaceClusterResult> {
        val n = records.size
        val visited = BooleanArray(n)
        val labels = IntArray(n) { -1 }
        var nextCluster = 0

        for (i in 0 until n) {
            if (visited[i]) continue
            visited[i] = true
            val neighbors = regionQuery(records, i, epsilon)
            if (neighbors.size < minPoints) continue
            val cid = nextCluster++
            labels[i] = cid
            val queue = neighbors.toMutableList()
            var cursor = 0
            while (cursor < queue.size) {
                val cand = queue[cursor++]
                if (!visited[cand]) {
                    visited[cand] = true
                    val sub = regionQuery(records, cand, epsilon)
                    if (sub.size >= minPoints) {
                        sub.forEach { if (!queue.contains(it)) queue.add(it) }
                    }
                }
                if (labels[cand] == -1) labels[cand] = cid
            }
        }
        return records.mapIndexed { idx, rec -> FaceClusterResult(rec.id, labels[idx]) }
    }

    private fun regionQuery(items: List<FaceEmbeddingRecord>, originIdx: Int, epsilon: Float): List<Int> {
        val origin = items[originIdx].vector
        return items.indices.filter { cosineDistance(origin, items[it].vector) <= epsilon }
    }

    private fun cosineDistance(a: List<Float>, b: List<Float>): Float {
        if (a.size != b.size || a.isEmpty()) return 1f
        var dot = 0f
        var normA = 0f
        var normB = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        val denom = (sqrt(normA) * sqrt(normB)).coerceAtLeast(1e-8f)
        return (1f - (dot / denom)).coerceIn(0f, 2f)
    }
}
