#version 120

uniform float radius;
uniform float time;
uniform vec4 pulsar;     // unit magnetic axis in world space, pulse intensity
uniform float nova;
varying float jet;
uniform int starType;
uniform sampler2D scene;
uniform vec4 sceneRect;
uniform vec4 lens;
uniform sampler2D terrain;
uniform vec4 depthRect;  // lower left of the copy, reciprocal texture size
varying vec3 center;
varying vec3 position;
varying vec2 plane;
varying vec4 flare;

// Interpolate the eight corners of a 3D lattice in two groups of four.
vec4 hash4(vec4 n) {
    n = fract(mod(n, 4096.0) * 0.1031);
    n *= n + 33.33;
    return fract(n * (n + n));
}

float latticeNoise(vec3 p) {
    vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float cell = dot(floor(p), vec3(1.0, 157.0, 113.0));
    vec4 corners = cell + vec4(0.0, 1.0, 157.0, 158.0);
    vec4 a = mix(hash4(corners), hash4(corners + 113.0), f.z);
    return mix(mix(a.x, a.y, f.x), mix(a.z, a.w, f.x), f.y);
}

mat2 turn(float a) {
    float s = sin(a), c = cos(a);
    return mat2(c, s, -s, c);
}

// Suppress fine convection cells when the star covers only a few pixels.
float detail(vec3 p, float footprint) {
    if (footprint >= 1.0) return 0.5;
    return mix(latticeNoise(p), 0.5, smoothstep(0.28, 1.0, footprint));
}

vec3 photosphere(vec3 n, float mu, float pixel) {
    float t = time;
    float flow = latticeNoise(n * 5.0 + vec3(0.0, t * 0.09, 0.0)) - 0.5;
    vec3 p = n + 0.055 * vec3(flow, latticeNoise(n.zxy * 9.0 - t * 0.08) - 0.5, -flow);
    if (starType == 2) {
        // Differential rotation, turbulent cloud belts and a hotter interior
        // shining through breaks in the brown dwarf's atmosphere.
        p.xz = turn(0.35 * sin(n.y * 13.0) + 0.4 * sin(t * 0.16) * n.y * n.y) * p.xz;
        float storm = latticeNoise(p * vec3(6.0, 24.0, 6.0) + flow);
        float band = sin(33.0 * p.y + 3.5 * storm + 1.5 * flow);
        float fine = detail(p * vec3(16.0, 110.0, 16.0), pixel * 90.0);
        float heat = clamp(0.22 + 0.2 * band + 0.50 * storm + 0.35 * (fine - 0.5), 0.0, 1.0);
        vec3 color = mix(vec3(0.15, 0.035, 0.055), vec3(0.84, 0.32, 0.115), heat);
        color += vec3(0.3, 0.35, 0.19) * smoothstep(0.66, 0.98, heat);
        return color * (0.32 + 0.68 * mu) + vec3(0.23, 0.054, 0.02) * pow(1.0 - mu, 4.0);
    }

    float cells = detail(p * 33.0 - t * 0.17, pixel * 33.0);
    float grain = detail(p * 96.0 + cells * 1.5 + t * 0.29, pixel * 96.0);
    float granules = 0.58 * cells + 0.42 * grain;
    if (starType == 1) {
        // Hot, nearly uniform blue-white continuum with fine, low contrast mottling.
        float flux = 0.91 + 0.14 * granules + 0.06 * flow;
        vec3 color = mix(vec3(0.36, 0.66, 1.0), vec3(1.0, 1.0, 1.0), pow(mu, 0.62));
        return color * vec3(flux, flux, 1.05);
    }

    float activity = latticeNoise(p * 12.0 + 1.5 * cells + t * 0.07);
    float heat = 0.56 * granules + 0.44 * activity + 0.32 * flow;
    float spots = smoothstep(0.68, 0.90, latticeNoise(p * 4.0 + 0.5 * granules) - 0.28 * flow);
    vec3 color = mix(vec3(0.54, 0.035, 0.008), vec3(1.15, 0.33, 0.045), smoothstep(0.10, 0.60, heat));
    color += vec3(0.3, 0.53, 0.32) * smoothstep(0.53, 0.84, heat);
    return color * (1.0 - 0.8 * spots) * (0.52 + 0.48 * mu);
}

vec3 corona(vec3 rim, float h, float pixel) {
    if (starType == 3) {
        float arc = latticeNoise(rim * 14.0 + time * 0.35);
        return vec3(0.30, 0.54, 1.0) * (0.8 + 0.4 * pulsar.w)
             * (exp(-h * 28.0) + (0.38 + arc * 0.48) * exp(-h * 8.0))
             * (1.0 - smoothstep(0.38, 0.60, h));
    }
    if (starType == 1) {
        float haze = exp(-8.5 * h) * (1.0 - smoothstep(0.33, 0.60, h));
        float wisps = latticeNoise(rim * 19.0 + vec3(0.0, time * 0.22, -h * 4.0));
        return vec3(0.37, 0.68, 1.0) * ((0.43 + 0.29 * wisps) * haze + 0.54 * exp(-48.0 * h));
    }
    if (starType == 2) {
        float polar = smoothstep(0.68, 0.97, abs(rim.y));
        float aurora = polar * latticeNoise(rim * 17.0 + time * 0.35);
        return (vec3(0.52, 0.12, 0.035) + aurora * vec3(0.48, 0.04, 0.35))
                * exp(-17.0 * h) * (1.0 - smoothstep(0.21, 0.36, h));
    }
    // Magnetically active red dwarf. Streamers follow the rotating limb,
    // with shorter, brighter plasma filaments rooted near the surface.
    float t = time * 0.24;
    float arc = latticeNoise(rim * 5.0 - t * 0.3);
    vec3 field = rim * (1.0 - h * 0.09) + h * vec3(0.16 * arc, -0.12, 0.15);
    float knots = latticeNoise(field * 18.0 + vec3(t, -h * 4.0, 0.0));
    float threads = detail(field * 75.0 + knots * 2.3 - t, pixel * 75.0);
    float plumes = (0.15 + 1.8 * knots * threads) * exp(-h * (15.0 - 11.5 * arc));
    float glow = 0.29 * exp(-4.3 * h) + 0.65 * exp(-42.0 * h);
    return (vec3(1.0, 0.19, 0.026) * glow + vec3(1.0, 0.30, 0.055) * plumes)
            * (1.0 - smoothstep(0.51, 0.85, h));
}

// A hot loop lifts off between two bright footpoints, then cools and disperses.
vec3 eruption(float h, float pixel) {
    float x = dot(plane, vec2(-flare.y, flare.x));
    if (dot(plane, flare.xy) < 0.90 || abs(x) > 0.38 || h > 0.68) return vec3(0.0);
    float turbulence = latticeNoise(vec3(x * 16.0, h * 13.0 - time, time * 0.6)) - 0.5;
    vec2 arc = vec2((x - h * 0.19) / (0.12 + 0.22 * flare.w), h / flare.w);
    float field = length(arc) + 0.14 * turbulence;
    float width = 0.055 + 2.0 * pixel;
    float strand = exp(-abs(field - 1.0) / width) + 0.48 * exp(-abs(field - 0.78) / width);
    float plasma = exp(-abs(field - 0.94) * 4.8) * (0.75 + turbulence);
    float roots = exp(-h * 15.0) * exp(-abs(field - 1.0) * 3.0);
    return flare.z * (1.0 - smoothstep(0.52, 0.68, h)) * (1.0 - smoothstep(0.30, 0.38, abs(x)))
        * (vec3(1.0, 0.19, 0.018) * plasma + vec3(1.0, 0.56, 0.18) * strand + vec3(1.3, 0.9, 0.62) * roots);
}

// Reconstruct eye-space distance to the first opaque fragment. Clearing the
// capture rectangle selects ordinary depth testing on unsupported framebuffers.
float solidDistance(vec2 screen, vec3 ray) {
    if (depthRect.z == 0.0) return 1.0e6;
    float depth = texture2D(terrain, (screen - depthRect.xy) * depthRect.zw).r;
    if (depth >= gl_DepthRange.far) return 1.0e6;
    float ndc = 2.0 * (depth - gl_DepthRange.near) / gl_DepthRange.diff - 1.0;
    return -gl_ProjectionMatrix[3].z / ((ndc + gl_ProjectionMatrix[2].z) * ray.z);
}

float surfaceDepth(vec3 ray, float distanceAlongRay) {
    vec4 clip = gl_ProjectionMatrix * vec4(ray * max(0.0001, distanceAlongRay), 1.0);
    return gl_DepthRange.near + gl_DepthRange.diff * (0.5 + 0.5 * clip.z / clip.w);
}

vec4 distortedScene(float r, float pixel, vec3 ray, float closest) {
    float h = max(0.0, r - 1.0);
    float span = starType == 2 ? 0.26 : 0.54;
    if (h >= span) return vec4(0.0);
    // Lensing and thermal shimmer, from compact remnants to cooler dwarfs.
    vec2 strength = starType == 3 ? vec2(0.14, 0.012) : starType == 1 ? vec2(0.060, 0.020) :
                    (starType == 0 ? vec2(0.022, 0.038) : vec2(0.006, 0.014));
    vec3 flow = vec3(plane * (9.0 - h * 2.0), time * 1.35 - h * 7.0);
    vec2 ripple = vec2(latticeNoise(flow), latticeNoise(flow.yzx + 37.4)) - 0.5;
    vec2 bend = (gl_FragCoord.xy - lens.xy) * strength.x / (r * r);
    vec2 heat = ripple * min(7.0, strength.y / pixel);
    vec2 p = gl_FragCoord.xy - sceneRect.xy + (heat - bend) * (1.0 - smoothstep(0.0, span, h));
    vec2 margin = min(p, sceneRect.zw - p);
    float valid = smoothstep(0.5, 5.0, min(margin.x, margin.y));
    // Never pull an occluding block across the silhouette with a displaced sample.
    if (valid <= 0.0 || solidDistance(p + sceneRect.xy, ray) < closest) return vec4(0.0);
    vec2 uv = clamp(p, vec2(0.5), sceneRect.zw - 0.5) * lens.zw;
    return vec4(texture2D(scene, uv).rgb, 1.0) * valid;
}

vec3 toStarSpace(vec3 direction) {
    vec3 n = (vec4(direction, 0.0) * gl_ModelViewMatrix).xyz;
    n.xy = turn(0.29) * n.xy;
    n.xz = turn(time * (starType == 2 ? 0.085 : 0.041)) * n.xz;
    return n;
}

vec3 neutronSurface(vec3 n, float mu) {
    float pole = abs(dot(n, pulsar.xyz));
    float crust = latticeNoise(n * 13.0 + time * 0.14);
    float flux = 0.5 + 0.5 * sin(pole * 39.0 + crust * 4.0 - time * 2.0);
    vec3 surface = mix(vec3(0.08, 0.20, 0.70), vec3(0.5, 0.86, 1.15), mu);
    surface += vec3(0.12, 0.24, 0.32) * (0.6 * flux + crust);
    surface += vec3(0.7, 0.92, 1.0) * (pow(pole, 15.0) + 0.5 * pow(1.0 - mu, 3.0));
    return surface * (0.90 + 0.32 * pulsar.w);
}

vec3 beam() {
    // Mask the far jet where its line of sight crosses the opaque sphere.
    vec3 ray = normalize(position);
    float t = dot(center, ray);
    vec3 delta = center - ray * t;
    if (t > 0.0 && length(position) > t && dot(delta, delta) < radius * radius) discard;
    float u = plane.y;
    float x = abs(plane.x) / (0.28 + 0.90 * u);
    float stream = 0.8 + 0.2 * sin(45.0 * u - time * 21.0 + x * 3.0);
    float intensity = (0.58 + 1.1 * pulsar.w) * (1.0 - smoothstep(0.42, 1.0, u));
    float core = exp(-x * x * 170.0);
    float sheath = exp(-x * x * 6.0) * (1.0 - x);
    return (vec3(1.0, 1.5, 1.8) * core + vec3(0.10, 0.50, 1.2) * sheath * stream) * intensity;
}

vec4 supernova(vec2 uv, float r) {
    vec3 p = vec3(uv, sqrt(max(0.0, 1.32 - r*r)));
    float clouds = latticeNoise(p * 6.0 - 2.0 * nova);
    float fine = latticeNoise(p * 23.0 + clouds * 3.5 + 3.0 * nova);
    float streak = latticeNoise(vec3(uv / max(r, 0.05) * 28.0, r * 4.0 - nova * 6.0));
    float shell = exp(-abs(r - 0.93 - 0.10 * (clouds - 0.5) - 0.05 * (fine - 0.5)) * 18.0);
    float gas = (0.13 + clouds + 0.65 * fine * streak) * (1.0 - smoothstep(0.66, 1.05, r));
    float flash = (1.0 - smoothstep(0.02, 0.57, nova)) * exp(-2.2 * r * r);
    float fade = (1.0 - smoothstep(0.70, 1.0, nova)) * (1.0 - smoothstep(1.04, 1.18, r));
    vec3 light = vec3(0.36, 0.74, 1.0) * shell * (0.6 + fine)
               + mix(vec3(1.2, 0.33, 0.05), vec3(0.62, 0.08, 0.12), nova) * gas
               + vec3(1.4, 1.6, 1.9) * flash
               + vec3(1.35, 0.77, 0.31) * pow(streak, 3.0) * (1.0 - r * 0.8);
    return vec4(light, min(1.0, gas * 0.48 + flash + shell * 0.6)) * fade;
}

void main() {
    if (jet != 0.0) {
        gl_FragDepth = gl_FragCoord.z;
        gl_FragColor = vec4(beam(), 0.0);
        return;
    }
    vec3 ray = normalize(position);
    float closest = dot(center, ray);
    if (nova > 0.0) {
        vec2 uv = plane / length(position);
        float impact = length(uv);
        if (impact >= 1.18) discard;
        // Clip the ray's path through the blast to the visible side of the terrain.
        float halfPath = radius * sqrt(1.18 * 1.18 - impact * impact);
        float front = max(0.0, closest - halfPath);
        float back = closest + halfPath;
        float visible = min(back, solidDistance(gl_FragCoord.xy, ray)) - front;
        if (visible <= 0.0) discard;
        gl_FragDepth = surfaceDepth(ray, front);
        float thickness = min(2.0 * halfPath, radius * 0.85);
        gl_FragColor = supernova(uv, impact) * smoothstep(0.0, thickness, visible);
        return;
    }
    float r = length(plane);
    float pixel = max(length(dFdx(plane)), length(dFdy(plane)));
    if (r > (starType == 0 ? 1.85 : (starType == 2 ? 1.36 : 1.60))) discard;

    // A single ray/sphere intersection gives the front surface and its true
    // depth. The atmosphere stays translucent and never writes a depth quad.
    vec3 offset = (closest * ray - center) / radius;
    float mu = sqrt(max(0.0, 1.0 - dot(offset, offset)));
    float distanceToSurface = closest - radius * mu;
    if (distanceToSurface <= 0.0) discard;
    float coverage = 1.0 - smoothstep(1.0 - pixel * 0.5, 1.0 + pixel * 0.5, r);
    float atmosphere = 1.0;
    if (r > 0.90 && depthRect.z > 0.0) {
        // Only the glow is translucent. Fade it over the visible column of
        // gas, while keeping the solid photosphere at its exact front depth.
        float halfGlow = radius * (starType == 2 ? 0.30 : 0.52);
        float remaining = solidDistance(gl_FragCoord.xy, ray) - closest;
        atmosphere = smoothstep(-halfGlow, halfGlow, remaining);
        if (r >= 1.0) {
            distanceToSurface = max(0.0, closest - halfGlow);
            if (remaining < 0.0) coverage = 0.0;
        }
    }
    gl_FragDepth = surfaceDepth(ray, distanceToSurface);

    // Transform to world space so the surface stays attached while orbiting.
    vec3 color = vec3(0.0);
    if (coverage > 0.0) {
        vec3 n = normalize(offset - mu * ray);
        if (starType == 3) color = neutronSurface((vec4(n, 0.0) * gl_ModelViewMatrix).xyz, mu) * coverage;
        else color = photosphere(toStarSpace(n), mu, pixel) * coverage;
    }
    if (r > 0.90) {
        // Anchor each streamer to the tangent point, even when crossing the limb.
        float ratio = radius / length(center);
        vec3 rim = normalize(position - center) * sqrt(max(0.0, 1.0 - ratio * ratio)) - normalize(center) * ratio;
        vec3 glow = corona(toStarSpace(rim), max(0.0, r - 1.0), pixel);
        if (flare.z > 0.0 && pixel < 0.05) glow += eruption(max(0.0, r - 1.0), pixel);
        color += glow * (atmosphere * (1.0 - coverage) + 0.37 * coverage * smoothstep(0.90, 1.0, r));
    }
    vec4 result = vec4(color, coverage);
    if (sceneRect.z > 0.0 && coverage < 1.0 && atmosphere > 0.5) {
        result += distortedScene(r, pixel, ray, closest) * ((1.0 - coverage) * (2.0 * atmosphere - 1.0));
    }
    gl_FragColor = result;
}
