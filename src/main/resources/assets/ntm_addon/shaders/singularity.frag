#version 120

uniform float time;
uniform vec3 tint;
uniform sampler2D scene;
uniform vec4 sceneRect; // framebuffer origin and copied size in pixels
uniform vec4 lens;      // projected center and inverse texture size
varying vec2 plane;
varying vec3 diskAxis;

// Curved-ray volume rendering in units of HBM's current singularity size.
void main() {
    float impact = length(plane);
    if (impact >= 4.45) discard;
    vec3 p = vec3(plane, -4.5);
    vec3 ray = vec3(0.0, 0.0, 1.0);
    vec3 tangent = normalize(cross(diskAxis, vec3(0.0, 0.0, 1.0)));
    vec3 radial = cross(tangent, diskAxis);
    vec3 light = vec3(0.0);
    float transmission = 1.0;
    float nearest = 5.0;
    for (int i = 0; i < 100; ++i) {
        float r2 = dot(p, p);
        float r = sqrt(r2);
        nearest = min(nearest, r);
        if (r < 0.66) {
            transmission = 0.0;
            break;
        }
        if (r > 4.5 && dot(p, ray) > 0.0) break;

        float height = abs(dot(p, diskAxis));
        float thickness = 0.08 + 0.045 * r;
        if (height < thickness && r > 1.05 && r < 3.9) {
            float angle = atan(dot(p, radial), dot(p, tangent));
            float phase = angle - time * 1.6 / (r * sqrt(r));
            float flow = sin(8.0 * phase + r * 14.0);
            float bands = 0.65 + 0.22 * flow + 0.13 * sin(43.0 * r + 3.0 * flow + 4.0 * phase);
            float density = (1.0 - smoothstep(0.0, thickness, height)) * bands;
            density *= smoothstep(1.05, 1.35, r) * (1.0 - smoothstep(2.4, 3.9, r));
            float heat = 1.0 - smoothstep(1.1, 3.5, r);
            vec3 emission = mix(tint, vec3(1.0, 0.95, 0.84), heat * heat * 0.72);
            light += transmission * density * emission * (0.32 + heat * 0.85);
            transmission *= 1.0 - density * 0.42;
        }
        // Inverse-square deflection approximates lensing around the opaque core.
        ray = normalize(ray - p * (0.034 / (r2 * r)));
        p += ray * 0.1;
    }

    float halo = exp(-2.6 * abs(nearest - 0.7)) * smoothstep(0.77, 1.1, impact);
    light += tint * halo * 0.52;
    float fade = 1.0 - smoothstep(3.9, 4.45, impact);
    vec4 disk = vec4(1.0 - exp(-light), 1.0 - transmission) * fade;
    if (sceneRect.z > 0.0 && transmission > 0.0 && impact < 3.4) {
        // Thin-lens mapping. Rays just outside the shadow can cross the center,
        // producing a reversed inner image. Ease back to the scene at the rim.
        float bend = 2.4 / max(impact * impact, 1.0);
        bend *= 1.0 - smoothstep(1.8, 3.4, impact);
        vec2 pixel = gl_FragCoord.xy - (gl_FragCoord.xy - lens.xy) * bend - sceneRect.xy;
        vec2 margin = min(pixel, sceneRect.zw - pixel);
        float valid = smoothstep(0.5, 5.0, min(margin.x, margin.y));
        vec2 uv = clamp(pixel, vec2(0.5), sceneRect.zw - 0.5) * lens.zw;
        // Fill only the transparent part. Ordinary blending supplies any missing
        // background at the viewport edge without smearing the last texel.
        disk += vec4(texture2D(scene, uv).rgb, 1.0) * (transmission * valid);
    }
    gl_FragColor = disk;
}
