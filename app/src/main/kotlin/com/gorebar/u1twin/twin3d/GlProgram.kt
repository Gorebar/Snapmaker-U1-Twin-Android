package com.gorebar.u1twin.twin3d

import android.opengl.GLES30.*

internal class GlProgram(vertex: String, fragment: String) {
    private val id = glCreateProgram()
    private val locations = HashMap<String, Int>()

    init {
        val shaders = listOf(compile(GL_VERTEX_SHADER, vertex), compile(GL_FRAGMENT_SHADER, fragment))
        shaders.forEach { glAttachShader(id, it) }
        glLinkProgram(id)
        val status = IntArray(1)
        glGetProgramiv(id, GL_LINK_STATUS, status, 0)
        check(status[0] == GL_TRUE) { "Link: ${glGetProgramInfoLog(id)}" }
        shaders.forEach(::glDeleteShader)
    }

    fun use() = glUseProgram(id)

    operator fun get(uniform: String): Int = locations.getOrPut(uniform) { glGetUniformLocation(id, uniform) }

    private fun compile(type: Int, source: String): Int {
        val shader = glCreateShader(type)
        glShaderSource(shader, source)
        glCompileShader(shader)
        val status = IntArray(1)
        glGetShaderiv(shader, GL_COMPILE_STATUS, status, 0)
        check(status[0] == GL_TRUE) { "Shader: ${glGetShaderInfoLog(shader)}" }
        return shader
    }
}
