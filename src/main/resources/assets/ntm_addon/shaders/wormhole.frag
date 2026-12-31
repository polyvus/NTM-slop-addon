#version 120

uniform float radius;
uniform float time;
uniform float daylight;
uniform vec3 sky;
uniform samplerCube exitView;
uniform sampler2D liveImage;
uniform vec2 liveSize;
uniform bool mapped;
uniform bool nestedView;
uniform sampler2D scene;
uniform vec4 sceneRect;
uniform vec4 lens;
varying vec3 center;
varying vec3 position;
varying vec3 worldRay;
varying vec4 aperture;
varying float lensStrength;
uniform vec2 rotation;

vec3 panorama(vec3 dir) {
    // Alpha zero in the terrain cube is open sky. Fill beyond the sampled
    // terrain with a horizon instead of stretching the last row of blocks.
    float sun = clamp(daylight, 0.0, 1.0);
    vec3 air = mix(gl_Fog.color.rgb, sky, smoothstep(0.0, 0.82, dir.y));
    vec3 ground = vec3(0.26, 0.36, 0.20) * (0.13 + 0.87 * sun);
    vec3 background = mix(ground, air, smoothstep(-0.09, 0.0, dir.y));
    if (!mapped) return background;
    vec4 terrain = textureCube(exitView, dir);
    return terrain.rgb * (0.22 + 0.78 * sun) + background * (1.0 - terrain.a);
}

vec4 localLens(float r) {
    if (sceneRect.z <= 0.0 || lensStrength <= 0.0) return vec4(0.0);
    // Rays that miss the throat curve around its outside and stay on this side.
    float gap = max(0.0, r - 1.0);
    float falloff = 1.0 - smoothstep(0.0, 0.64, gap);
    // Keep samples on their own side of the rim, including at the horizon.
    float turn = 0.088 * falloff * lensStrength / (gap + 0.075);
    vec2 shift = (gl_FragCoord.xy - lens.xy) * (cos(turn) - 1.0);
    vec2 p = gl_FragCoord.xy - sceneRect.xy + shift;
    vec2 margin = min(p, sceneRect.zw - p);
    float valid = smoothstep(0.5, 4.0, min(margin.x, margin.y));
    return vec4(texture2D(scene, p * lens.zw).rgb, 1.0) * (valid * falloff);
}

void main() {
    // Use the very same local basis as the camera and the arrival normal.
    float scale = length(worldRay);
    vec3 ray = worldRay / scale;
    float along = dot(center, ray);
    float b = length(cross(center, ray)) / radius;
    float halfChord = radius * sqrt(max(0.0, 1.0 - b*b));
    bool inside = aperture.w == 0.0;
    bool reverse = aperture.w < 0.0;
    float r = length(ray - aperture.xyz) * abs(aperture.w);
    if (inside) {
        // Trace the ray to the sphere. Its exit hemisphere tells us which
        // world lies beyond the central ring. The rim now has parallax even
        // when strafing or looking straight at the ground.
        vec3 hit = ray * (along + halfChord) - center;
        r = 1.0 - dot(hit, aperture.xyz) / radius;
    } else if (reverse) {
        r = 2.0 - r;
    }
    // Inside the opening the remote view starts at the eye. Testing against
    // the far surface would draw the local floor across the passage.
    float front = inside || reverse ? 0.0 : along - halfChord;
    // In a recursive view the next ring can pass through an avatar or a
    // stair. Composite at the actual disk so nearer geometry stays visible.
    if (nestedView && !inside && !reverse) {
        front = dot(center, aperture.xyz) / max(0.0001, dot(ray, aperture.xyz));
    }
    float pixel = max(fwidth(r), 0.0001);
    if (r >= 1.65 || (!inside && !reverse && along <= 0.0 && r > 1.0)) discard;
    vec4 clip = gl_ProjectionMatrix * vec4(position * (max(0.001, front) / scale), 1.0);
    gl_FragDepth = gl_DepthRange.near + gl_DepthRange.diff * (0.5 + 0.5 * clip.z / clip.w);

    float cover = 1.0 - smoothstep(1.0 - pixel, 1.0 + pixel, r);
    vec4 light = vec4(0.0);
    if (liveSize.x > 0.0) {
        light = vec4(texture2D(liveImage, gl_FragCoord.xy / liveSize).rgb, 1.0) * cover;
    } else if (cover > 0.0) {
        // While chunks stream in, sample the preview with the same rotated
        // world ray as the live view so the horizon doesn't flip or curl.
        vec3 dir = ray;
        dir.xz = mat2(rotation.x, rotation.y, -rotation.y, rotation.x) * dir.xz;
        light = vec4(panorama(dir), 1.0) * cover;
    }
    if (!inside && !reverse && cover < 1.0) light += (1.0 - cover) * localLens(r);
    float edge = abs(r - 1.0);
    float glint = 0.84 + 0.16 * sin(ray.x * 7.0 + ray.y * 3.0 - time * 1.4);
    vec3 tint = mix(vec3(1.0, 0.64, 0.31), vec3(0.34, 0.90, 1.0), smoothstep(0.985, 1.015, r));
    light.rgb += tint * glint * (0.49 * exp(-edge / max(0.004, pixel)) + 0.12 * exp(-edge * 29.0));
    gl_FragColor = light;
}
