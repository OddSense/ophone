#version 330

#moj_import <minecraft:dynamictransforms.glsl>

// What the camera sees now. This is drawn on a cylinder around it, which is unrolled.
uniform sampler2D Sampler0;

out vec4 fragColor;

void main() {
    // The way that this place of the cylinder is in: all around from left to right, and up.
    float around = ColorModulator.x + gl_FragCoord.x * ColorModulator.z, up = ColorModulator.y + gl_FragCoord.y * ColorModulator.z;
    vec4 at = ModelViewMat * vec4(-sin(around), up, cos(around), 0.0);
    vec2 place = at.xy / at.w;
    if (at.w <= 0.0 || abs(place.x) > 1.0 || abs(place.y) > 1.0) discard;
    // It gets see-through toward what's there already, so whatever moves has no hard edge.
    float part = smoothstep(0.0, 1.0, (gl_FragCoord.x - ModelOffset.x) * ModelOffset.y);
    fragColor = vec4(texture(Sampler0, place * 0.5 + 0.5).rgb, ModelOffset.y == 0.0 ? 1.0 : part);
}
