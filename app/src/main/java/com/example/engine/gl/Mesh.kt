package com.example.engine.gl

import android.opengl.GLES30
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer

class GlProgram(vertexSource: String, fragmentSource: String, label: String) {
    val id: Int

    init {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertexSource, "$label-VS")
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragmentSource, "$label-FS")
        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vs)
        GLES30.glAttachShader(program, fs)
        GLES30.glLinkProgram(program)
        val linkStatus = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            val info = GLES30.glGetProgramInfoLog(program)
            GLES30.glDeleteProgram(program)
            throw RuntimeException("Shader link failed [$label]: $info")
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        id = program
    }

    private fun compileShader(type: Int, src: String, label: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            Log.e("NegmGL", "Shader compile error [$label]: $log")
            GLES30.glDeleteShader(shader)
            throw RuntimeException("Shader compile failed [$label]: $log")
        }
        return shader
    }

    fun use() = GLES30.glUseProgram(id)
    fun uniform(name: String): Int = GLES30.glGetUniformLocation(id, name)
    fun dispose() = GLES30.glDeleteProgram(id)
}

/**
 * Interleaved vertex format: pos(3) + normal(3) + uv(2) + color(3) = 11 floats (44 bytes)
 */
class GlMesh(vertices: FloatArray, indices: IntArray) {
    val vao: Int
    private val vbo: Int
    private val ebo: Int
    val indexCount: Int = indices.size

    private var instVbo: Int = 0
    private var instanceCount: Int = 0

    init {
        val vaos = IntArray(1)
        val bufs = IntArray(2)
        GLES30.glGenVertexArrays(1, vaos, 0)
        GLES30.glGenBuffers(2, bufs, 0)
        vao = vaos[0]
        vbo = bufs[0]
        ebo = bufs[1]

        GLES30.glBindVertexArray(vao)

        val vb: FloatBuffer = ByteBuffer.allocateDirect(vertices.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(vertices)
                position(0)
            }
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.size * 4, vb, GLES30.GL_STATIC_DRAW)

        val ib: IntBuffer = ByteBuffer.allocateDirect(indices.size * 4)
            .order(ByteOrder.nativeOrder()).asIntBuffer().apply {
                put(indices)
                position(0)
            }
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ebo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, ib, GLES30.GL_STATIC_DRAW)

        val stride = 11 * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 6 * 4)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 3, GLES30.GL_FLOAT, false, stride, 8 * 4)

        GLES30.glBindVertexArray(0)
    }

    /**
     * Attaches per-instance matrices (16 floats) + RGBA tint (4 floats) = 20 floats/instance
     * Enables real hardware GPU Instancing via glDrawElementsInstanced!
     */
    fun uploadInstances(data: FloatArray, count: Int) {
        instanceCount = count
        if (count <= 0) return
        if (instVbo == 0) {
            val bufs = IntArray(1)
            GLES30.glGenBuffers(1, bufs, 0)
            instVbo = bufs[0]
        }
        GLES30.glBindVertexArray(vao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instVbo)
        val fb = ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(data)
                position(0)
            }
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, fb, GLES30.GL_STATIC_DRAW)

        val instStride = 20 * 4
        for (col in 0..3) {
            val loc = 4 + col
            GLES30.glEnableVertexAttribArray(loc)
            GLES30.glVertexAttribPointer(loc, 4, GLES30.GL_FLOAT, false, instStride, col * 4 * 4)
            GLES30.glVertexAttribDivisor(loc, 1)
        }
        GLES30.glEnableVertexAttribArray(8)
        GLES30.glVertexAttribPointer(8, 4, GLES30.GL_FLOAT, false, instStride, 16 * 4)
        GLES30.glVertexAttribDivisor(8, 1)

        GLES30.glBindVertexArray(0)
    }

    fun draw() {
        GLES30.glBindVertexArray(vao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
    }

    fun drawInstanced(maxInstances: Int = instanceCount) {
        val count = maxInstances.coerceAtMost(instanceCount)
        if (count <= 0) return
        GLES30.glBindVertexArray(vao)
        GLES30.glDrawElementsInstanced(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_INT, 0, count)
        GLES30.glBindVertexArray(0)
    }

    fun dispose() {
        GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
        GLES30.glDeleteBuffers(1, intArrayOf(ebo), 0)
        if (instVbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(instVbo), 0)
        GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
    }
}
