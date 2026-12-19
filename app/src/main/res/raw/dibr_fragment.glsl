precision mediump float;

varying vec2 vTexCoord;

uniform sampler2D uColorTex;
uniform sampler2D uDepthTex;

// Stereoscopic parameters
uniform float uDepthStrength;     // 0.0 to 2.0 (maps 0% to 200%)
uniform float uConvergence;       // -0.5 to 0.5 (zero-parallax plane)
uniform float uEdgeBlurStrength;  // 0.0 to 1.0 (disocclusion hole-fill / edge softening)
uniform float uInvertDepth;       // 0.0 or 1.0
uniform float uSwapEyes;          // 0.0 or 1.0
uniform float uBypassAiSbs;       // 0.0 = AI DIBR, 1.0 = native SBS passthrough
uniform int uAspectMode;          // 0 = Fit, 1 = 16:9 Lock, 2 = Stretch
uniform float uSourceAspect;      // width / height of source frame
uniform float uTargetEyeAspect;   // width / height of single eye viewport

float sampleFilteredDepth(vec2 uv) {
    float radius = 0.002 + uEdgeBlurStrength * 0.014;
    float d0 = texture2D(uDepthTex, clamp(uv, 0.0, 1.0)).r;
    if (uEdgeBlurStrength <= 0.01) {
        return mix(d0, 1.0 - d0, uInvertDepth);
    }
    float d1 = texture2D(uDepthTex, clamp(uv + vec2(radius, 0.0), 0.0, 1.0)).r;
    float d2 = texture2D(uDepthTex, clamp(uv - vec2(radius, 0.0), 0.0, 1.0)).r;
    float d3 = texture2D(uDepthTex, clamp(uv + vec2(0.0, radius), 0.0, 1.0)).r;
    float d4 = texture2D(uDepthTex, clamp(uv - vec2(0.0, radius), 0.0, 1.0)).r;
    float d = (d0 * 0.36) + (d1 + d2 + d3 + d4) * 0.16;
    return mix(d, 1.0 - d, uInvertDepth);
}

vec2 applyAspect(vec2 eyeUv) {
    if (uAspectMode == 2) {
        return eyeUv; // Stretch
    }
    float desiredAspect = (uAspectMode == 1) ? (16.0 / 9.0) : uSourceAspect;
    if (desiredAspect <= 0.01 || uTargetEyeAspect <= 0.01) {
        return eyeUv;
    }
    float ratio = uTargetEyeAspect / desiredAspect;
    vec2 centered = eyeUv - 0.5;
    if (ratio > 1.0) {
        centered.x *= ratio;
    } else {
        centered.y /= ratio;
    }
    return centered + 0.5;
}

void main() {
    float isRightHalf = step(0.5, vTexCoord.x);
    vec2 eyeUv = vec2(fract(vTexCoord.x * 2.0), vTexCoord.y);

    // Effective eye sign (-1.0 for left eye, +1.0 for right eye)
    float eyeIndex = mix(isRightHalf, 1.0 - isRightHalf, uSwapEyes);
    float eyeSign = mix(-1.0, 1.0, eyeIndex);

    // Native SBS bypass mode passes source halves directly through
    if (uBypassAiSbs > 0.5) {
        vec2 fitted = applyAspect(eyeUv);
        if (fitted.x < 0.0 || fitted.x > 1.0 || fitted.y < 0.0 || fitted.y > 1.0) {
            gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
            return;
        }
        vec2 sbsUv = vec2(eyeIndex * 0.5 + fitted.x * 0.5, fitted.y);
        gl_FragColor = texture2D(uColorTex, sbsUv);
        return;
    }

    vec2 baseUv = applyAspect(eyeUv);
    if (baseUv.x < 0.0 || baseUv.x > 1.0 || baseUv.y < 0.0 || baseUv.y > 1.0) {
        gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }

    // Two-pass iterative backward DIBR refinement to reduce tearing artifacts
    float maxShift = 0.022 * uDepthStrength;
    float d0 = sampleFilteredDepth(baseUv);
    float disp0 = (d0 - 0.5 - uConvergence) * maxShift * eyeSign;
    vec2 estUv = clamp(vec2(baseUv.x - disp0, baseUv.y), 0.0, 1.0);

    float d1 = sampleFilteredDepth(estUv);
    float disp1 = (d1 - 0.5 - uConvergence) * maxShift * eyeSign;
    vec2 warpedUv = vec2(baseUv.x - disp1, baseUv.y);

    // Subtle hole-fill blend across high depth gradients (disocclusion boundaries)
    float grad = abs(d1 - d0);
    vec2 clampedUv = clamp(warpedUv, 0.0, 1.0);
    vec4 color = texture2D(uColorTex, clampedUv);

    if (uEdgeBlurStrength > 0.01 && grad > 0.08) {
        float fillOffset = 0.004 * uEdgeBlurStrength * eyeSign;
        vec4 neighbor = texture2D(uColorTex, clamp(warpedUv + vec2(fillOffset, 0.0), 0.0, 1.0));
        float blend = clamp((grad - 0.08) * 3.0 * uEdgeBlurStrength, 0.0, 0.65);
        color = mix(color, neighbor, blend);
    }

    // Soft vignette on out-of-bounds horizontal warp to avoid hard border clamping lines
    float edgeMask = 1.0;
    if (warpedUv.x < 0.0) {
        edgeMask = clamp(1.0 + warpedUv.x * 18.0, 0.0, 1.0);
    } else if (warpedUv.x > 1.0) {
        edgeMask = clamp(1.0 - (warpedUv.x - 1.0) * 18.0, 0.0, 1.0);
    }

    gl_FragColor = vec4(color.rgb * edgeMask, 1.0);
}
