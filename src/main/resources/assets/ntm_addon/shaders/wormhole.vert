#version 120

uniform float radius;
uniform float diskRadius;
uniform vec3 returnSide;
varying vec4 aperture;
varying float lensStrength;
varying vec3 center;
varying vec3 position;
varying vec3 worldRay;

void main() {
    center = -gl_ModelViewMatrixInverse[3].xyz;
    // The projected rim is the same from both worlds. A negative scale
    // swaps which one fills the disk during the interpolated crossing.
    float d = length(center);
    vec3 axis = d > 0.00001 ? center / d : vec3(0,0,-1);
    bool arrived = dot(returnSide, returnSide) > 0.0000001;
    bool inside = d < radius;
    bool reverse = !inside && arrived && dot(returnSide, center) < 0.0;
    if (inside && arrived) {
        // Keep the passage oriented toward the entry while crossing the
        // center. At either end its orientation matches the exterior view.
        vec3 back = normalize(returnSide);
        float offset = dot(center, back);
        // Use the travel chord so ground-level paths across large spheres
        // change sides smoothly even when they pass well below the center.
        float spanSq = max(0.000001, radius * radius - d * d + offset * offset);
        float radial = min(1.0, 1.5 * offset * offset / spanSq);
        axis = normalize((1.0 - radial) * radius * back + radial * sign(offset) * center);
    }
    // Use the same projected opening as the recursive frustum. The physical
    // crossing and interior ray test always use the actual sphere radius.
    float disk = max(radius, diskRadius);
    float sine = disk * inversesqrt(d * d + disk * disk);
    float chord = sine * sqrt(2.0 / (1.0 + sqrt(max(0.0, 1.0 - sine*sine))));
    aperture = vec4(axis, inside ? 0.0 : (reverse ? -1.0 : 1.0) / max(chord, 0.00001));

    vec3 screenCenter = gl_ModelViewMatrix[3].xyz;
    // Near the throat the tangent cone crosses the camera plane. Reconstruct
    // rays in screen space instead of clipping a camera-facing quad in half.
    vec2 ndc = gl_Vertex.xy;
    float z = -screenCenter.z;
    // Fade distortion as the center moves out of view during a sideways pass.
    lensStrength = smoothstep(1.0, 1.65, z / radius);
    if (!reverse && z > 2.0 * radius) {
        vec4 clip = gl_ProjectionMatrix * vec4(screenCenter, 1.0);
        vec2 focal = vec2(gl_ProjectionMatrix[0][0], gl_ProjectionMatrix[1][1]);
        vec2 extent = 1.9 * radius * focal * (1.0 + abs(screenCenter.xy)/z) / (z - 1.7 * radius);
        ndc = clamp(clip.xy / clip.w + gl_Vertex.xy * extent, vec2(-1.0), vec2(1.0));
    }
    vec4 point = gl_ProjectionMatrixInverse * vec4(ndc, -1.0, 1.0);
    position = point.xyz / point.w;
    worldRay = mat3(gl_ModelViewMatrixInverse) * position;
    gl_Position = vec4(ndc, 0.0, 1.0);
}
