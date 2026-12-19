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
uniform int uInputFormatMode;     // 0 = AI 2D->3D DIBR, 1 = Native SBS, 2 = OU->SBS, 3 = 2D Mirror
uniform float uStereoShift;       // -0.15 to +0.15 horizontal alignment shift for SBS/OU
uniform int uAspectMode;          // 0 = Fit, 1 = 16:9 Lock, 2 = Full-Eye Fill
uniform float uSourceAspect;      // width / height of source frame
uniform float uTargetEyeAspect;   // Perceived single-eye aspect ratio on glasses (16:9)

float sampleFilteredDepth(vec2 uv) {
    float radius = 0.003 + uEdgeBlurStrength * 0.012;
    float d0 = texture2D(uDepthTex, clamp(uv, 0.0, 1.0)).r;
    if (uEdgeBlurStrength <= 0.01) {
        return mix(d0, 1.0 - d0, uInvertDepth);
    }
    float d1 = texture2D(uDepthTex, clamp(uv + vec2(radius, 0.0), 0.0, 1.0)).r;
    float d2 = texture2D(uDepthTex, clamp(uv - vec2(radius, 0.0), 0.0, 1.0)).r;
    float d3 = texture2D(uDepthTex, clamp(uv + vec2(0.0, radius), 0.0, 1.0)).r;
    float d4 = texture2D(uDepthTex, clamp(uv - vec2(0.0, radius), 0.0, 1.0)).r;
    float d = (d0 * 0.40) + (d1 + d2 + d3 + d4) * 0.15;
    return mix(d, 1.0 - d, uInvertDepth);
}

vec2 applyAspect(vec2 eyeUv, float effectiveSourceAspect) {
    // Full-Eye Fill maps the entire 16:9 content across 100% of each eye panel with zero shrinking
    if (uAspectMode == 2) {
        return eyeUv;
    }
    float desiredAspect = (uAspectMode == 1) ? (16.0 / 9.0) : effectiveSourceAspect;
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

    // Effective eye index (0.0 = left eye, 1.0 = right eye)
    float eyeIndex = mix(isRightHalf, 1.0 - isRightHalf, uSwapEyes);
    // Opposite horizontal shift per eye for real stereoscopic disparity
    float eyeSign = mix(-1.0, 1.0, eyeIndex);

    // Mode 1: Native SBS passthrough with alignment shift
    if (uInputFormatMode == 1) {
        vec2 fitted = applyAspect(eyeUv, uSourceAspect * 0.5);
        if (fitted.x < 0.0 || fitted.x > 1.0 || fitted.y < 0.0 || fitted.y > 1.0) {
            gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
            return;
        }
        float shiftedX = clamp(fitted.x + uStereoShift * eyeSign, 0.0, 1.0);
        vec2 sbsUv = vec2(eyeIndex * 0.5 + shiftedX * 0.5, fitted.y);
        gl_FragColor = texture2D(uColorTex, sbsUv);
        return;
    }

    // Mode 2: Over-Under (Top-Bottom) to SBS real-time conversion with alignment shift
    if (uInputFormatMode == 2) {
        vec2 fitted = applyAspect(eyeUv, uSourceAspect * 2.0);
        if (fitted.x < 0.0 || fitted.x > 1.0 || fitted.y < 0.0 || fitted.y > 1.0) {
            gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
            return;
        }
        float shiftedX = clamp(fitted.x + uStereoShift * eyeSign, 0.0, 1.0);
        vec2 ouUv = vec2(shiftedX, eyeIndex * 0.5 + fitted.y * 0.5);
        gl_FragColor = texture2D(uColorTex, ouUv);
        return;
    }

    // Mode 3: Pure 2D mono mirrored into both eyes
    if (uInputFormatMode == 3) {
        vec2 fitted = applyAspect(eyeUv, uSourceAspect);
        if (fitted.x < 0.0 || fitted.x > 1.0 || fitted.y < 0.0 || fitted.y > 1.0) {
            gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
            return;
        }
        gl_FragColor = texture2D(uColorTex, fitted);
        return;
    }

    // Mode 0: AI 2D -> 3D DIBR warping (strong, clear parallax on XREAL Air 2)
    vec2 baseUv = applyAspect(eyeUv, uSourceAspect);
    if (baseUv.x < 0.0 || baseUv.x > 1.0 || baseUv.y < 0.0 || baseUv.y > 1.0) {
        gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }

    // 0.036 per eye = ~7.2% total foreground/background separation at 100% intensity
    float maxShift = 0.036 * uDepthStrength;
    float d0 = sampleFilteredDepth(baseUv);
    float disp0 = (d0 - 0.5 - uConvergence) * maxShift * eyeSign;
    vec2 estUv = clamp(vec2(baseUv.x - disp0, baseUv.y), 0.0, 1.0);

    float d1 = sampleFilteredDepth(estUv);
    float disp1 = (d1 - 0.5 - uConvergence) * maxShift * eyeSign;
    vec2 warpedUv = vec2(baseUv.x - disp1 + uStereoShift * eyeSign, baseUv.y);

    float grad = abs(d1 - d0);
    vec2 clampedUv = clamp(warpedUv, 0.0, 1.0);
    vec4 color = texture2D(uColorTex, clampedUv);

    if (uEdgeBlurStrength > 0.01 && grad > 0.07) {
        float fillOffset = 0.005 * uEdgeBlurStrength * eyeSign;
        vec4 neighbor = texture2D(uColorTex, clamp(warpedUv + vec2(fillOffset, 0.0), 0.0, 1.0));
        float blend = clamp((grad - 0.07) * 3.0 * uEdgeBlurStrength, 0.0, 0.6);
        color = mix(color, neighbor, blend);
    }

    gl_FragColor = vec4(color.rgb, 1.0);
}
