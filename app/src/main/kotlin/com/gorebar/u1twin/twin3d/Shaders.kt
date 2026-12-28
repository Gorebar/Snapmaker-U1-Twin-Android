package com.gorebar.u1twin.twin3d

/** Feature ordinals must match [com.gorebar.u1twin.domain.gcode.Feature]; bit layout, MoveInfo. */
internal object Shaders {
    /** One instance per move: a bead built from [aStart] to [aEnd] using only gl_VertexID. */
    const val BEAD_VERTEX = """#version 300 es
precision highp float;
precision highp int;
layout(location = 0) in vec3 aStart;
layout(location = 1) in vec3 aEnd;
layout(location = 2) in uint aInfo;
uniform mat4 uViewProjection;
uniform int uFirst;
uniform float uHeadMove;
uniform float uFraction;
uniform uint uHidden;
uniform bool uGhost;
uniform int uColorMode;
uniform vec3 uToolColors[32];
uniform vec3 uFeatureColors[16];
uniform float uMaxZ;
out vec3 vNormal;
out vec3 vColor;
out vec3 vWorld;
out float vFresh;

vec3 ramp(float t) {
    return clamp(vec3(1.5 - abs(4.0 * t - 3.0), 1.5 - abs(4.0 * t - 2.0), 1.5 - abs(4.0 * t - 1.0)), 0.08, 1.0);
}

void main() {
    uint feature = (aInfo >> 5) & 15u;
    vec3 along = aEnd - aStart;
    float len = length(along);
    bool shell = feature == 1u || feature == 3u || feature == 6u;
    if (feature == 14u || len < 0.0005 || ((uHidden >> feature) & 1u) == 1u || (uGhost && !shell)) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }
    float width = float((aInfo >> 9) & 255u) * 0.01;
    float height = float((aInfo >> 17) & 127u) * 0.01;
    vec3 dir = along / len;
    vec3 side = normalize(cross(vec3(0.0, 0.0, 1.0), dir) + vec3(0.0, 1e-6, 0.0));
    vec3 up = cross(dir, side);
    vec3 end = mix(aStart, aEnd, uFraction);

    // Roof profile: ridge on top, eaves at the bottom. The underside is never seen, so it is not drawn.
    vec3 position;
    if (gl_VertexID < 6) {
        int corner = gl_VertexID % 3;
        vNormal = corner == 1 ? up : corner == 0 ? side : -side;
        position = (gl_VertexID < 3 ? aStart : end) +
            (corner == 1 ? up * height * 0.5 : vNormal * width * 0.5 - up * height * 0.5);
    } else {
        float direction = gl_VertexID == 6 ? -1.0 : 1.0;
        vNormal = dir * direction;
        position = (gl_VertexID == 6 ? aStart : end) + vNormal * width * 0.5 - up * height * 0.5;
    }
    // G-code Z is the top of the bead.
    position.z -= height * 0.5;

    if (uColorMode == 1) vColor = uFeatureColors[feature];
    else if (uColorMode == 2) vColor = ramp(clamp(float(aInfo >> 24) * 2.0 / 300.0, 0.0, 1.0));
    else if (uColorMode == 3) vColor = ramp(clamp(aEnd.z / uMaxZ, 0.0, 1.0));
    else vColor = uToolColors[aInfo & 31u];

    vFresh = uHeadMove < 0.0 ? 0.0 : exp(-(uHeadMove - float(uFirst + gl_InstanceID)) / 45.0);
    vWorld = position;
    gl_Position = uViewProjection * vec4(position, 1.0);
}
"""

    private const val LIGHTING = """
uniform vec3 uEye;
uniform vec3 uNozzle;
uniform float uHeat;

vec3 shade(vec3 albedo, vec3 normal, vec3 world, float gloss) {
    vec3 view = normalize(uEye - world);
    vec3 key = normalize(vec3(-0.45, -0.6, 0.9));
    vec3 base = albedo * 0.95 + 0.035;
    float sky = 0.5 + 0.5 * normal.z;
    vec3 light = mix(vec3(0.20, 0.19, 0.27), vec3(0.50, 0.53, 0.62), sky);
    light += vec3(0.80, 0.76, 0.70) * max(dot(normal, key), 0.0);
    light += vec3(0.16, 0.20, 0.34) * max(dot(normal, vec3(0.7, 0.6, 0.1)), 0.0);
    float specular = pow(max(dot(normal, normalize(key + view)), 0.0), 32.0) * gloss;
    float rim = pow(1.0 - max(dot(normal, view), 0.0), 3.0) * 0.16;
    vec3 toNozzle = uNozzle - world;
    float glow = uHeat / (1.0 + dot(toNozzle, toNozzle) * 0.03);
    base *= 0.82;
    return base * light + specular + rim * vec3(0.55, 0.65, 1.0) + (base * 0.7 + 0.12) * glow * vec3(1.1, 0.42, 0.10);
}
"""

    const val BEAD_FRAGMENT = """#version 300 es
precision highp float;
in vec3 vNormal;
in vec3 vColor;
in vec3 vWorld;
in float vFresh;
uniform bool uGhost;
out vec4 color;
$LIGHTING
void main() {
    vec3 normal = normalize(vNormal);
    if (uGhost) {
        vec3 view = normalize(uEye - vWorld);
        float edge = pow(1.0 - abs(dot(normal, view)), 1.5);
        // Seen from above, every remaining layer adds up on the same pixel.
        float stacked = mix(1.0, 0.08, smoothstep(0.55, 0.98, view.z));
        color = vec4(mix(vColor, vec3(0.35, 0.55, 1.0), 0.65) * (0.05 + 0.05 * edge) * stacked, 0.0);
        return;
    }
    vec3 lit = shade(vColor, normal, vWorld, 0.28);
    color = vec4(lit + vFresh * uHeat * vec3(0.8, 0.28, 0.05), 1.0);
}
"""

    const val SOLID_VERTEX = """#version 300 es
precision highp float;
layout(location = 0) in vec3 aPosition;
layout(location = 1) in vec3 aNormal;
uniform mat4 uViewProjection;
uniform vec3 uOffset;
uniform vec3 uScale;
out vec3 vNormal;
out vec3 vWorld;
void main() {
    vWorld = aPosition * uScale + uOffset;
    vNormal = aNormal / uScale;
    gl_Position = uViewProjection * vec4(vWorld, 1.0);
}
"""

    const val SOLID_FRAGMENT = """#version 300 es
precision highp float;
in vec3 vNormal;
in vec3 vWorld;
uniform vec4 uColor;
uniform vec3 uEmission;
out vec4 color;
$LIGHTING
void main() {
    color = vec4(shade(uColor.rgb, normalize(vNormal), vWorld, 0.5) + uEmission, uColor.a);
}
"""

    /** Build plate: a unit quad with an analytic, anti-aliased 10 mm grid. */
    const val BED_FRAGMENT = """#version 300 es
precision highp float;
in vec3 vNormal;
in vec3 vWorld;
out vec4 color;
uniform vec3 uNozzle;
uniform float uHeat;

float lines(vec2 p, float step, float thickness) {
    vec2 cell = abs(fract(p / step - 0.5) - 0.5) * step;
    vec2 blur = fwidth(p);
    vec2 line = 1.0 - smoothstep(vec2(thickness), vec2(thickness) + blur * 1.5, cell);
    return max(line.x, line.y) * clamp(step / (max(blur.x, blur.y) * 6.0), 0.0, 1.0);
}

void main() {
    vec2 p = vWorld.xy - vec2(0.5, 1.0);
    vec3 base = mix(vec3(0.115, 0.115, 0.145), vec3(0.075, 0.075, 0.10), length(p - 135.0) / 190.0);
    base += lines(p, 10.0, 0.06) * vec3(0.055, 0.06, 0.09);
    base += lines(p, 50.0, 0.12) * vec3(0.10, 0.11, 0.18);
    float border = min(min(p.x, p.y), min(270.0 - p.x, 270.0 - p.y));
    base += (1.0 - smoothstep(0.5, 1.6, border)) * vec3(0.30, 0.28, 0.55);
    vec3 toNozzle = uNozzle - vWorld;
    base += vec3(0.9, 0.34, 0.08) * uHeat * 0.55 / (1.0 + dot(toNozzle, toNozzle) * 0.010);
    color = vec4(base, 1.0);
}
"""

    const val BACKGROUND_VERTEX = """#version 300 es
out vec2 vUv;
void main() {
    vUv = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
    gl_Position = vec4(vUv * 2.0 - 1.0, 1.0, 1.0);
}
"""

    const val BACKGROUND_FRAGMENT = """#version 300 es
precision highp float;
in vec2 vUv;
out vec4 color;
void main() {
    vec3 shade = mix(vec3(0.030, 0.028, 0.045), vec3(0.085, 0.075, 0.150), smoothstep(0.0, 1.0, vUv.y));
    shade += vec3(0.05, 0.035, 0.10) * (1.0 - smoothstep(0.0, 0.7, distance(vUv, vec2(0.5, 0.55))));
    // Dithering: dark gradients show bands on 8-bit panels.
    float noise = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453);
    color = vec4(shade + (noise - 0.5) / 255.0, 1.0);
}
"""

    const val GLOW_VERTEX = """#version 300 es
precision highp float;
uniform mat4 uViewProjection;
uniform vec3 uNozzle;
uniform vec2 uSize;
out vec2 vUv;
void main() {
    vUv = vec2(gl_VertexID & 1, gl_VertexID >> 1) * 2.0 - 1.0;
    gl_Position = uViewProjection * vec4(uNozzle, 1.0);
    gl_Position.xy += vUv * uSize;
}
"""

    const val GLOW_FRAGMENT = """#version 300 es
precision highp float;
in vec2 vUv;
uniform float uHeat;
out vec4 color;
void main() {
    float d = max(1.0 - length(vUv), 0.0);
    color = vec4(vec3(1.0, 0.42, 0.12) * uHeat * (d * d * 0.5 + pow(d, 8.0)), 0.0);
}
"""
}
