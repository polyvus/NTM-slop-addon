#version 120

uniform float radius;
uniform int starType;
uniform float time;
uniform vec4 pulsar;
uniform float nova;
varying float jet;
varying vec3 center;
varying vec3 position;
varying vec2 plane;
varying vec4 flare;

void main() {
    center = gl_ModelViewMatrix[3].xyz;
    vec3 forward = normalize(center + vec3(0.0, 0.0, -0.00001));
    vec3 basis = abs(forward.y) < 0.999 ? vec3(0.0, 1.0, 0.0) : vec3(0.0, 0.0, 1.0);
    vec3 right = normalize(cross(forward, basis));
    vec3 up = cross(right, forward);
    // Choose a new active region each cycle. Compute the eruption envelope
    // and projected direction per vertex instead of per fragment.
    flare = vec4(0.0);
    jet = gl_Vertex.z;
    if (nova > 0.0) {
        // Bound the expanding sphere by its tangent cone. Inside the shockwave
        // every view ray can hit gas, even when the center is behind the eye.
        float outer = radius * 1.18;
        float d2 = dot(center, center);
        if (d2 <= outer * outer * 1.001) {
            gl_Position = vec4(gl_Vertex.xy, 0.0, 1.0);
            position = (gl_ProjectionMatrixInverse * gl_Position).xyz;
        } else {
            float scale = outer * inversesqrt(1.0 - outer * outer / d2);
            position = center + (right * gl_Vertex.x + up * gl_Vertex.y) * scale;
            gl_Position = gl_ProjectionMatrix * vec4(position, 1.0);
        }
        plane = vec2(dot(position, right), dot(position, up)) * (sqrt(d2) / radius);
        return;
    }
    if (jet != 0.0) {
        vec3 axis = gl_NormalMatrix * pulsar.xyz * jet;
        vec3 side = cross(axis, forward);
        side = length(side) < 0.001 ? right : normalize(side);
        float u = 0.5 + 0.5 * gl_Vertex.y;
        plane = vec2(gl_Vertex.x * (0.28 + 0.90 * u), u);
        position = center + axis * (0.95 * radius + 14.0 * u)
                          + side * plane.x;
        gl_Position = gl_ProjectionMatrix * vec4(position, 1.0);
        return;
    }
    if (starType == 0) {
        float cycle = time * 0.125;
        float age = fract(cycle);
        float angle = floor(cycle) * 2.39996 + 0.35 + age * 0.14;
        vec3 axis = gl_NormalMatrix * vec3(0.286, 0.958, 0.0);
        vec2 north = vec2(dot(axis, right), dot(axis, up));
        north = length(north) > 0.001 ? normalize(north) : vec2(0.0, 1.0);
        flare.xy = mat2(cos(angle), sin(angle), -sin(angle), cos(angle)) * north;
        flare.z = smoothstep(0.0, 0.09, age) * (1.0 - smoothstep(0.22, 0.78, age));
        flare.w = 0.10 + 0.40 * smoothstep(0.0, 0.63, age);
    }
    // Extend only as far as the visible corona of each type.
    float reach = starType == 0 ? 1.85 : (starType == 2 ? 1.36 : 1.60);
    plane = gl_Vertex.xy * reach;
    // A sphere's apparent radius grows faster than a flat disk at close range.
    float scale = radius * inversesqrt(max(0.001, 1.0 - radius * radius / max(dot(center, center), 0.001)));
    position = center + (right * plane.x + up * plane.y) * scale;
    gl_Position = gl_ProjectionMatrix * vec4(position, 1.0);
}
