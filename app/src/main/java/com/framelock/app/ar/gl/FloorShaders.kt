package com.framelock.app.ar.gl

internal const val FLOOR_VERTEX = """
    uniform mat4 viewProjection;
    attribute vec3 world;
    attribute vec2 local;
    varying mediump vec2 uv;
    void main() {
        uv = local;
        gl_Position = viewProjection * vec4(world, 1.0);
    }
"""

internal const val FLOOR_FRAGMENT = """
    precision mediump float;
    varying mediump vec2 uv;
    uniform vec4 tint;
    uniform int style;

    float ellipse(vec2 p, vec2 radii) {
        return 1.0 - smoothstep(0.88, 1.0, length(p / radii));
    }

    void main() {
        float alpha = 1.0;
        if (style == 1) {
            float falloff = 1.0 - abs(uv.y);
            alpha = falloff * falloff;
        } else if (style == 2 || style == 3) {
            float r = length(uv);
            alpha = 1.0 - smoothstep(0.055, 0.10, abs(r - 0.88));
            if (style == 3) {
                // Two soles and heels inside the stand marker.
                vec2 foot = vec2(abs(uv.x) - 0.29, uv.y);
                float sole = ellipse(foot + vec2(0.0, 0.19), vec2(0.18, 0.37));
                float heel = ellipse(foot - vec2(0.0, 0.38), vec2(0.14, 0.15));
                alpha = max(alpha, max(sole, heel));
            }
        }
        gl_FragColor = vec4(tint.rgb, tint.a * alpha);
    }
"""
