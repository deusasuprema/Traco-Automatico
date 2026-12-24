package com.tracolivre.automator

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.exp

data class TracePoint(val x: Float, val y: Float)
data class TraceStroke(val points: List<TracePoint>)
private data class EdgeMap(val edges: BooleanArray, val strengths: FloatArray)

object TraceProcessor {
    private const val MAX_SIDE = 320
    private const val MAX_STROKES = 2400
    private const val MAX_POINTS_PER_STROKE = 180
    fun recommendDetail(bitmap: Bitmap): Int {
        val scale = min(1f, MAX_SIDE.toFloat() / max(bitmap.width, bitmap.height))
        val width = max(2, (bitmap.width * scale).roundToInt())
        val height = max(2, (bitmap.height * scale).roundToInt())
        val scaled = Bitmap.createScaledBitmap(bitmap, width, height, true)
        val pixels = IntArray(width * height)
        scaled.getPixels(pixels, 0, width, 0, 0, width, height)
        if (scaled !== bitmap) scaled.recycle()

        val gray = IntArray(pixels.size) { index ->
            val color = pixels[index]
            val luminance = (android.graphics.Color.red(color) * 299 +
                android.graphics.Color.green(color) * 587 +
                android.graphics.Color.blue(color) * 114) / 1000
            val alpha = android.graphics.Color.alpha(color)
            (luminance * alpha + 255 * (255 - alpha)) / 255
        }
        val filteredGray = bilateralFilter(gray, width, height)
        val eligiblePixels = max(1, (width - 2) * (height - 2))
        val targetEdgeDensity = 0.022f
        var bestDetail = 55
        var bestDifference = Float.MAX_VALUE
        for (candidate in 15..85 step 5) {
            val edgeMap = detectEdges(
                gray = filteredGray,
                width = width,
                height = height,
                detail = candidate
            )
            var edgeCount = 0
            edgeMap.edges.forEach { if (it) edgeCount++ }
            val edgeDensity = edgeCount.toFloat() / eligiblePixels
            val difference = abs(edgeDensity - targetEdgeDensity)
            if (difference < bestDifference) {
                bestDifference = difference
                bestDetail = candidate
            }
        }
        return bestDetail
    }

    fun trace(
        bitmap: Bitmap,
        detail: Int,
        contrast: Int = 100,
        smoothing: Int = 0
    ): List<TraceStroke> {
        val scale = min(1f, MAX_SIDE.toFloat() / max(bitmap.width, bitmap.height))
        val width = max(2, (bitmap.width * scale).roundToInt())
        val height = max(2, (bitmap.height * scale).roundToInt())
        val scaled = Bitmap.createScaledBitmap(bitmap, width, height, true)
        val pixels = IntArray(width * height)
        scaled.getPixels(pixels, 0, width, 0, 0, width, height)
        if (scaled !== bitmap) scaled.recycle()

        val sourceGray = IntArray(pixels.size) { index ->
            val color = pixels[index]
            val luminance = (android.graphics.Color.red(color) * 299 +
                android.graphics.Color.green(color) * 587 +
                android.graphics.Color.blue(color) * 114) / 1000
            val alpha = android.graphics.Color.alpha(color)
            (luminance * alpha + 255 * (255 - alpha)) / 255
        }
        val gray = adjustGray(sourceGray, width, height, contrast, smoothing)
        val filteredGray = bilateralFilter(gray, width, height)
        val edgeMap = detectEdges(filteredGray, width, height, detail)
        val edges = edgeMap.edges

        val visitedLinks = IntArray(edges.size)
        val result = ArrayList<TraceStroke>()
        val directionX = intArrayOf(1, 1, 0, -1, -1, -1, 0, 1)
        val directionY = intArrayOf(0, 1, 1, 1, 0, -1, -1, -1)

        fun neighbors(index: Int): List<Int> {
            val x = index % width
            val y = index / width
            val found = ArrayList<Int>(8)
            for (dy in -1..1) {
                for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = x + dx
                    val ny = y + dy
                    if (nx in 0 until width && ny in 0 until height) {
                        if (dx != 0 && dy != 0) {
                            val horizontal = y * width + nx
                            val vertical = ny * width + x
                            if (edges[horizontal] || edges[vertical]) continue
                        }
                        val next = ny * width + nx
                        if (edges[next]) found.add(next)
                    }
                }
            }
            return found
        }

        fun linkDirection(from: Int, to: Int): Int {
            val dx = to % width - from % width
            val dy = to / width - from / width
            return directionX.indices.first { directionX[it] == dx && directionY[it] == dy }
        }

        fun linkVisited(from: Int, to: Int): Boolean =
            visitedLinks[from] and (1 shl linkDirection(from, to)) != 0

        fun markLinkVisited(from: Int, to: Int) {
            val direction = linkDirection(from, to)
            val reverseDirection = (direction + 4) % 8
            visitedLinks[from] = visitedLinks[from] or (1 shl direction)
            visitedLinks[to] = visitedLinks[to] or (1 shl reverseDirection)
        }

        fun traceFrom(start: Int, firstNext: Int) {
            val indices = ArrayList<Int>()
            indices.add(start)
            markLinkVisited(start, firstNext)
            var previous = start
            var current = firstNext
            while (indices.size <= edges.size) {
                indices.add(current)
                if (current != start && neighbors(current).size != 2) break
                val choices = neighbors(current).filter {
                    it != previous && !linkVisited(current, it)
                }
                if (choices.isEmpty()) break
                val next = if (choices.size == 1) {
                    choices.first()
                } else {
                    choices.maxBy { candidate ->
                        val incomingX = current % width - previous % width
                        val incomingY = current / width - previous / width
                        val outgoingX = candidate % width - current % width
                        val outgoingY = candidate / width - current / width
                        val alignment = incomingX * outgoingX + incomingY * outgoingY
                        val gradientStrength = edgeMap.strengths[candidate]
                        alignment * 2048f + gradientStrength
                    }
                }
                markLinkVisited(current, next)
                previous = current
                current = next
                if (current == start) {
                    indices.add(current)
                    break
                }
            }

            if (indices.size < 2) return
            val pixelPoints = indices.map { index ->
                TracePoint((index % width).toFloat(), (index / width).toFloat())
            }
            val simplified = simplify(pixelPoints, 0.55f).map { point ->
                TracePoint(point.x / (width - 1), point.y / (height - 1))
            }
            val limited = if (simplified.size <= MAX_POINTS_PER_STROKE) {
                simplified
            } else {
                List(MAX_POINTS_PER_STROKE) { pointIndex ->
                    simplified[pointIndex * (simplified.size - 1) / (MAX_POINTS_PER_STROKE - 1)]
                }
            }
            if (limited.size >= 2) result.add(TraceStroke(limited))
        }

        for (index in edges.indices) {
            if (!edges[index]) continue
            val adjacent = neighbors(index)
            if (adjacent.size == 2) continue
            adjacent.filterNot { linkVisited(index, it) }
                .forEach { next -> traceFrom(index, next) }
        }
        for (index in edges.indices) {
            if (!edges[index]) continue
            neighbors(index).filterNot { linkVisited(index, it) }
                .forEach { next -> traceFrom(index, next) }
        }
        check(result.size <= MAX_STROKES) {
            "A imagem gerou mais de $MAX_STROKES traços. Reduza o detalhe e prepare novamente."
        }
        return result
    }

    private fun detectEdges(
        gray: IntArray,
        width: Int,
        height: Int,
        detail: Int
    ): EdgeMap {
        val magnitude = FloatArray(gray.size)
        val direction = IntArray(gray.size)

        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {
                val index = y * width + x
                val gx =
                    -gray[index - width - 1] + gray[index - width + 1] -
                    2 * gray[index - 1] + 2 * gray[index + 1] -
                    gray[index + width - 1] + gray[index + width + 1]
                val gy =
                    -gray[index - width - 1] - 2 * gray[index - width] -
                    gray[index - width + 1] +
                    gray[index + width - 1] + 2 * gray[index + width] +
                    gray[index + width + 1]
                val gxFloat = gx.toFloat()
                val gyFloat = gy.toFloat()
                magnitude[index] = sqrt(gxFloat * gxFloat + gyFloat * gyFloat)

                val angle = kotlin.math.atan2(gyFloat.toDouble(), gxFloat.toDouble())
                    .let { if (it < 0.0) it + kotlin.math.PI else it }
                val quarter = kotlin.math.PI / 4.0
                direction[index] = when {
                    angle < quarter || angle >= 7 * quarter -> 0
                    angle < 3 * quarter -> 1
                    angle < 5 * quarter -> 2
                    else -> 3
                }
            }
        }

        val suppressed = FloatArray(gray.size)
        val histogram = IntArray(2049)
        var magnitudeCount = 0

        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {
                val index = y * width + x
                val current = magnitude[index]
                val (first, second) = when (direction[index]) {
                    0 -> index - 1 to index + 1
                    1 -> index - width - 1 to index + width + 1
                    2 -> index - width to index + width
                    else -> index - width + 1 to index + width - 1
                }
                if (current >= magnitude[first] && current >= magnitude[second]) {
                    suppressed[index] = current
                    if (current > 0f) {
                        histogram[current.roundToInt().coerceIn(0, histogram.lastIndex)]++
                        magnitudeCount++
                    }
                }
            }
        }

        if (magnitudeCount == 0) return EdgeMap(BooleanArray(gray.size), suppressed)
        val detailValue = detail.coerceIn(0, 100)
        val percentile = 0.98f - detailValue * 0.0018f
        val targetRank = (magnitudeCount * percentile).roundToInt().coerceAtLeast(1)
        var cumulative = 0
        var thresholdBin = histogram.lastIndex
        for (bin in histogram.indices) {
            cumulative += histogram[bin]
            if (cumulative >= targetRank) {
                thresholdBin = bin
                break
            }
        }
        val highThreshold = max(18f, thresholdBin.toFloat())
        val lowThreshold = highThreshold * 0.42f
        val edges = BooleanArray(gray.size)
        val queue = java.util.ArrayDeque<Int>()
        for (index in suppressed.indices) {
            if (suppressed[index] >= highThreshold) {
                edges[index] = true
                queue.add(index)
            }
        }
        while (queue.isNotEmpty()) {
            val index = queue.removeFirst()
            val x = index % width
            val y = index / width
            for (dy in -1..1) {
                for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = x + dx
                    val ny = y + dy
                    if (nx in 0 until width && ny in 0 until height) {
                        val neighbor = ny * width + nx
                        if (!edges[neighbor] && suppressed[neighbor] >= lowThreshold
                        ) {
                            edges[neighbor] = true
                            queue.add(neighbor)
                        }
                    }
                }
            }
        }
        removeWeakSpeckles(edges, suppressed, highThreshold, width, height)
        return EdgeMap(edges, suppressed)
    }

    private fun bilateralFilter(source: IntArray, width: Int, height: Int): IntArray {
        val spatialWeights = FloatArray(25)
        val spatialSigmaSquared = 2f * 1.5f * 1.5f
        for (dy in -2..2) {
            for (dx in -2..2) {
                spatialWeights[(dy + 2) * 5 + dx + 2] =
                    exp(-(dx * dx + dy * dy) / spatialSigmaSquared)
            }
        }
        val rangeWeights = FloatArray(256) { difference ->
            exp(-(difference * difference) / (2f * 28f * 28f))
        }
        val result = IntArray(source.size)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val center = source[y * width + x]
                var weightedTotal = 0f
                var totalWeight = 0f
                for (dy in -2..2) {
                    val neighborY = (y + dy).coerceIn(0, height - 1)
                    for (dx in -2..2) {
                        val neighborX = (x + dx).coerceIn(0, width - 1)
                        val neighbor = source[neighborY * width + neighborX]
                        val weight = spatialWeights[(dy + 2) * 5 + dx + 2] *
                            rangeWeights[abs(center - neighbor)]
                        weightedTotal += neighbor * weight
                        totalWeight += weight
                    }
                }
                result[y * width + x] = (weightedTotal / totalWeight).roundToInt()
            }
        }
        return result
    }

    private fun removeWeakSpeckles(
        edges: BooleanArray,
        strengths: FloatArray,
        highThreshold: Float,
        width: Int,
        height: Int
    ) {
        val visited = BooleanArray(edges.size)
        val queue = IntArray(edges.size)
        val component = IntArray(edges.size)
        for (start in edges.indices) {
            if (!edges[start] || visited[start]) continue
            var head = 0
            var tail = 0
            var componentSize = 0
            var strengthTotal = 0f
            queue[tail++] = start
            visited[start] = true
            while (head < tail) {
                val index = queue[head++]
                component[componentSize++] = index
                strengthTotal += strengths[index]
                val x = index % width
                val y = index / width
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = x + dx
                        val ny = y + dy
                        if (nx !in 0 until width || ny !in 0 until height) continue
                        val neighbor = ny * width + nx
                        if (edges[neighbor] && !visited[neighbor]) {
                            visited[neighbor] = true
                            queue[tail++] = neighbor
                        }
                    }
                }
            }
            val averageStrength = strengthTotal / componentSize
            if (componentSize <= 4 && averageStrength < highThreshold * 1.45f) {
                for (index in 0 until componentSize) edges[component[index]] = false
            }
        }
    }

    private fun adjustGray(
        source: IntArray,
        width: Int,
        height: Int,
        contrast: Int,
        smoothing: Int
    ): IntArray {
        var gray = source
        repeat(smoothing.coerceIn(0, 4)) {
            val blurred = gray.copyOf()
            for (y in 1 until height - 1) {
                for (x in 1 until width - 1) {
                    var total = 0
                    for (dy in -1..1) {
                        for (dx in -1..1) total += gray[(y + dy) * width + x + dx]
                    }
                    blurred[y * width + x] = total / 9
                }
            }
            gray = blurred
        }
        val factor = contrast.coerceIn(50, 150) / 100f
        return IntArray(gray.size) { index ->
            ((gray[index] - 128) * factor + 128).roundToInt().coerceIn(0, 255)
        }
    }

    private fun simplify(points: List<TracePoint>, tolerance: Float): List<TracePoint> {
        if (points.size <= 2) return points
        val keep = BooleanArray(points.size)
        keep[0] = true
        keep[points.lastIndex] = true
        val ranges = java.util.ArrayDeque<Pair<Int, Int>>()
        ranges.push(0 to points.lastIndex)
        val toleranceSquared = tolerance * tolerance

        while (ranges.isNotEmpty()) {
            val (first, last) = ranges.pop()
            var greatestDistance = toleranceSquared
            var greatestIndex = -1
            val start = points[first]
            val end = points[last]
            val dx = end.x - start.x
            val dy = end.y - start.y
            val lengthSquared = dx * dx + dy * dy

            for (index in first + 1 until last) {
                val point = points[index]
                val distanceSquared = if (lengthSquared == 0f) {
                    val px = point.x - start.x
                    val py = point.y - start.y
                    px * px + py * py
                } else {
                    val projection = (((point.x - start.x) * dx + (point.y - start.y) * dy) /
                        lengthSquared).coerceIn(0f, 1f)
                    val px = point.x - (start.x + projection * dx)
                    val py = point.y - (start.y + projection * dy)
                    px * px + py * py
                }
                if (distanceSquared > greatestDistance) {
                    greatestDistance = distanceSquared
                    greatestIndex = index
                }
            }

            if (greatestIndex >= 0) {
                keep[greatestIndex] = true
                ranges.push(first to greatestIndex)
                ranges.push(greatestIndex to last)
            }
        }
        return points.indices.filter { keep[it] }.map(points::get)
    }
}
