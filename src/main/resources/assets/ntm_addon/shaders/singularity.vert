#version 120

varying vec2 plane;
varying vec3 diskAxis;

void main() {
    // Billboard in eye space. Keep the disk normal anchored in the world.
    vec3 center = gl_ModelViewMatrix[3].xyz;
    vec3 forward = normalize(center + vec3(0.0, 0.0, -0.00001));
    vec3 right = normalize(cross(forward, vec3(0.0, 1.0, 0.0)));
    vec3 up = cross(right, forward);
    vec3 axis = gl_NormalMatrix * normalize(vec3(0.18, 1.0, 0.26));
    diskAxis = vec3(dot(axis, right), dot(axis, up), dot(axis, forward));
    plane = sign(gl_Vertex.xy) * 4.5;
    gl_Position = gl_ProjectionMatrix * vec4(center + right * gl_Vertex.x + up * gl_Vertex.y, 1.0);
}
