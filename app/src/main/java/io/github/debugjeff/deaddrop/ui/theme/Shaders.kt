package io.github.debugjeff.deaddrop.ui.theme

/**
 * AGSL fragment shader for the ambient background glow: a value-noise field
 * run through two layers of domain warp so it drifts and folds organically
 * (light moving behind glass) rather than just sliding in a straight line,
 * colored across the indigo -> blue -> violet palette and confined to a soft
 * radial falloff around [iOrigin] so it reads as one glow, not full-screen
 * noise.
 *
 * Uniforms:
 *  iResolution - viewport size in px
 *  iTime       - seconds since the animation started, increases forever
 *  iOrigin     - glow center in 0..1 UV space, varies per screen
 */
const val AmbientGlowShader = """
    uniform float2 iResolution;
    uniform float iTime;
    uniform float2 iOrigin;

    half3 palette(float t) {
        half3 indigo = half3(0.102, 0.184, 0.420);
        half3 blue   = half3(0.298, 0.435, 1.000);
        half3 violet = half3(0.482, 0.361, 0.941);
        half3 c = mix(indigo, blue, smoothstep(0.0, 0.6, t));
        c = mix(c, violet, smoothstep(0.5, 1.0, t));
        return c;
    }

    float hash(float2 p) {
        float3 p3 = fract(float3(p.x, p.y, p.x) * 0.1031);
        p3 += dot(p3, p3.yzx + 33.33);
        return fract((p3.x + p3.y) * p3.z);
    }

    float valueNoise(float2 p) {
        float2 i = floor(p);
        float2 f = fract(p);
        float a = hash(i);
        float b = hash(i + float2(1.0, 0.0));
        float c = hash(i + float2(0.0, 1.0));
        float d = hash(i + float2(1.0, 1.0));
        float2 u = f * f * (3.0 - 2.0 * f);
        return mix(a, b, u.x) + (c - a) * u.y * (1.0 - u.x) + (d - b) * u.x * u.y;
    }

    float warpedField(float2 uv, float t) {
        float2 p = uv;
        p += 0.35 * float2(valueNoise(p * 1.6 + t * 0.06), valueNoise(p * 1.6 - t * 0.05));
        p += 0.18 * float2(valueNoise(p * 3.1 - t * 0.09), valueNoise(p * 3.1 + t * 0.07));
        return valueNoise(p * 1.3 + t * 0.04);
    }

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / iResolution.xy;
        float aspect = iResolution.x / iResolution.y;

        float2 cuv = uv - iOrigin;
        cuv.x *= aspect;

        float field = warpedField(cuv * 1.4, iTime);
        float dist = length(cuv);
        float falloff = smoothstep(1.15, 0.0, dist);

        float intensity = clamp(field * falloff, 0.0, 1.0);
        half3 color = palette(field);
        float alpha = clamp(intensity * 0.9, 0.0, 0.85);

        return half4(color * alpha, alpha);
    }
"""
