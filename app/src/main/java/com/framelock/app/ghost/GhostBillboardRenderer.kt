package com.framelock.app.ghost

import android.graphics.Bitmap
import android.opengl.GLES20.*
import android.opengl.GLUtils
import android.opengl.Matrix
import com.google.ar.core.Frame
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Premultiplied transparent textures in the existing AR preview, never in captured media. */
internal class GhostBillboardRenderer {
    private data class Texture(val bitmap:Bitmap,val name:Int)
    private val textures=mutableMapOf<Int,Texture>()
    private val vertices=ByteBuffer.allocateDirect(4*5*4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val view=FloatArray(16)
    private val projection=FloatArray(16)
    private val vp=FloatArray(16)
    private var program=0
    fun create(shader:(Int,String)->Int) {
        textures.clear()
        program=glCreateProgram()
        glAttachShader(program,shader(GL_VERTEX_SHADER,"""
            attribute vec3 position;
            attribute vec2 uvIn;
            uniform mat4 vp;
            varying vec2 uv;
            void main(){gl_Position=vp*vec4(position,1.0);uv=uvIn;}
        """))
        glAttachShader(program,shader(GL_FRAGMENT_SHADER,"""
            precision mediump float;
            uniform sampler2D image;
            uniform float silhouette;
            varying vec2 uv;
            void main(){
              vec4 c=texture2D(image,uv);
              c.rgb=mix(c.rgb,vec3(.7)*c.a,silhouette);
              gl_FragColor=c*.48;
            }
        """))
        glBindAttribLocation(program,0,"position")
        glBindAttribLocation(program,1,"uvIn")
        glLinkProgram(program)
        val status=IntArray(1)
        glGetProgramiv(program,GL_LINK_STATUS,status,0)
        check(status[0]!=0) { glGetProgramInfoLog(program) }
    }

    fun clear() {
        textures.values.forEach { glDeleteTextures(1,intArrayOf(it.name),0) }
        textures.clear()
    }

    fun draw(frame:Frame,people:List<LockedPerson>,anchors:Map<Int,WorldBillboard>,slots:List<GhostSlot>) {
        val active=people.filter { it.index in anchors && !it.image.isRecycled }
        for(index in textures.keys.toList()) if(active.none { it.index==index && it.image===textures[index]?.bitmap }) {
            glDeleteTextures(1,intArrayOf(textures.remove(index)!!.name),0)
        }
        if(active.isEmpty()) return
        frame.camera.getViewMatrix(view,0)
        frame.camera.getProjectionMatrix(projection,0,.1f,30f)
        Matrix.multiplyMM(vp,0,projection,0,view,0)
        glUseProgram(program)
        glUniformMatrix4fv(glGetUniformLocation(program,"vp"),1,false,vp,0)
        glUniform1i(glGetUniformLocation(program,"image"),0)
        glActiveTexture(GL_TEXTURE0)
        glEnable(GL_BLEND)
        glBlendFunc(GL_ONE,GL_ONE_MINUS_SRC_ALPHA)
        glEnableVertexAttribArray(0); glEnableVertexAttribArray(1)
        try {
            for(person in active) {
                val corners=anchors.getValue(person.index).corners
                val texture=textures[person.index] ?: run {
                    val id=IntArray(1)
                    glGenTextures(1,id,0)
                    glBindTexture(GL_TEXTURE_2D,id[0])
                    glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR)
                    glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
                    glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE)
                    glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE)
                    GLUtils.texImage2D(GL_TEXTURE_2D,0,person.image,0)
                    Texture(person.image,id[0]).also { textures[person.index]=it }
                }
                glBindTexture(GL_TEXTURE_2D,texture.name)
                glUniform1f(glGetUniformLocation(program,"silhouette"),if(slots[person.index].rearView) 1f else 0f)
                vertices.clear()
                for(i in listOf(0,1,3,2)) {
                    val point=corners[i]
                    vertices.put(point.x.toFloat()).put(point.y.toFloat()).put(point.z.toFloat())
                    vertices.put(if(i==1 || i==2) 1f else 0f).put(if(i>=2) 1f else 0f)
                }
                vertices.position(0)
                glVertexAttribPointer(0,3,GL_FLOAT,false,20,vertices)
                vertices.position(3)
                glVertexAttribPointer(1,2,GL_FLOAT,false,20,vertices)
                glDrawArrays(GL_TRIANGLE_STRIP,0,4)
            }
        } finally {
            glDisableVertexAttribArray(0); glDisableVertexAttribArray(1); glDisable(GL_BLEND)
            glBindTexture(GL_TEXTURE_2D,0)
        }
    }
}
