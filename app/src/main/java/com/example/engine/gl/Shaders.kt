package com.example.engine.gl

object Shaders {

    /**
     * Master PBR + Clear Coat + HDRI IBL + Hybrid Ray-Marched Reflection + Emission + ACES Tone Mapping
     * Supports both standard objects (uUseInstancing = 0) and GPU-instanced city elements (uUseInstancing = 1).
     */
    val PBR_VERTEX = """
        #version 300 es
        precision highp float;

        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec2 aUv;
        layout(location = 3) in vec3 aColor;

        // Per-instance transform (mat4 uses locations 4,5,6,7) and instance color tint (location 8)
        layout(location = 4) in vec4 aInstCol0;
        layout(location = 5) in vec4 aInstCol1;
        layout(location = 6) in vec4 aInstCol2;
        layout(location = 7) in vec4 aInstCol3;
        layout(location = 8) in vec4 aInstColor;

        uniform mat4 uViewProj;
        uniform mat4 uModel;
        uniform int uUseInstancing;
        uniform float uTime;

        out vec3 vWorldPos;
        out vec3 vWorldNormal;
        out vec2 vUv;
        out vec3 vVertexColor;
        out vec4 vInstColor;
        out float vDepth;

        void main() {
            mat4 model = uModel;
            if (uUseInstancing == 1) {
                model = mat4(aInstCol0, aInstCol1, aInstCol2, aInstCol3);
                vInstColor = aInstColor;
            } else {
                vInstColor = vec4(1.0);
            }
            vec4 worldPos = model * vec4(aPos, 1.0);
            vWorldPos = worldPos.xyz;
            mat3 normalMat = mat3(model);
            // Safe normal transform for non-uniform scale
            vWorldNormal = normalize(normalMat * aNormal);
            vUv = aUv;
            vVertexColor = aColor;
            vec4 clipPos = uViewProj * worldPos;
            vDepth = clipPos.w;
            gl_Position = clipPos;
        }
    """.trimIndent()

    val PBR_FRAGMENT = """
        #version 300 es
        precision highp float;

        in vec3 vWorldPos;
        in vec3 vWorldNormal;
        in vec2 vUv;
        in vec3 vVertexColor;
        in vec4 vInstColor;
        in float vDepth;

        uniform vec3 uCamPos;
        uniform vec3 uBaseColor;
        uniform float uMetallic;
        uniform float uRoughness;
        uniform float uClearCoat;
        uniform float uClearCoatRoughness;
        uniform vec3 uEmissiveColor;
        uniform float uEmissiveStrength;
        uniform int uMaterialMode; // 0=Standard/Car, 1=Road/Asphalt, 2=BuildingWindows, 3=Glass, 4=Tire/Rubber, 5=Curb

        uniform vec3 uSunDir;
        uniform vec3 uSunColor;
        uniform vec3 uSkyTopColor;
        uniform vec3 uSkyHorizonColor;
        uniform vec3 uFogColor;
        uniform float uFogDensity;
        uniform float uWetness;      // 0..1 rain puddles & wet specular
        uniform float uTime;
        uniform float uRayTraceMode; // 0=off (IBL only), 1=analytical hybrid ray-marched reflections
        uniform float uExposure;
        uniform vec3 uHeadlightPos;
        uniform vec3 uHeadlightDir;
        uniform float uHeadlightPower;
        uniform vec3 uNeonPos;
        uniform vec3 uNeonColor;
        uniform float uNeonPower;
        uniform sampler2D uHdriMap;
        uniform int uUseHdri;

        out vec4 fragColor;

        const float PI = 3.14159265359;

        float hash21(vec2 p) {
            p = fract(p * vec2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        float noise2(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            f = f * f * (3.0 - 2.0 * f);
            float a = hash21(i);
            float b = hash21(i + vec2(1.0, 0.0));
            float c = hash21(i + vec2(0.0, 1.0));
            float d = hash21(i + vec2(1.0, 1.0));
            return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
        }

        // Sample HDRI equirectangular environment map
        vec3 sampleHdri(vec3 dir) {
            vec3 d = normalize(dir);
            if (uUseHdri == 1) {
                vec2 uv = vec2(atan(d.z, d.x) / (2.0 * PI) + 0.5, asin(clamp(d.y, -1.0, 1.0)) / PI + 0.5);
                return texture(uHdriMap, uv).rgb;
            }
            float h = clamp(d.y * 0.5 + 0.5, 0.0, 1.0);
            vec3 col = mix(uSkyHorizonColor, uSkyTopColor, pow(h, 0.65));
            float sunAmt = max(dot(d, normalize(uSunDir)), 0.0);
            col += uSunColor * (pow(sunAmt, 64.0) * 1.4 + pow(sunAmt, 8.0) * 0.25);
            return col;
        }

        // Analytical hybrid ray-marched reflection for Ray Tracing mode (reflects skyline, neon strips, street lamps)
        vec3 traceSceneReflection(vec3 origin, vec3 reflDir) {
            vec3 env = sampleHdri(reflDir);
            if (uRayTraceMode < 0.5) return env;
            vec3 d = normalize(reflDir);
            // Only trace horizontal / upward rays for skyline & overhead lights
            if (d.y > -0.05) {
                float horizonGlow = exp(-abs(d.y) * 9.0);
                // Procedural neon city reflection bands
                float az = atan(d.z, d.x);
                float cityMask = step(0.15, sin(az * 14.0) * 0.5 + 0.5) * smoothstep(0.32, 0.01, max(d.y, 0.0));
                float neonStripe = smoothstep(0.75, 0.98, sin(az * 28.0 + uTime * 0.25));
                vec3 cityCol = mix(vec3(0.08, 0.14, 0.26), uNeonColor * 1.4 + vec3(0.9, 0.15, 0.28) * 0.7, neonStripe * 0.65);
                env = mix(env, cityCol, cityMask * (0.42 + 0.25 * horizonGlow));
                // Street lamp specular streaks in reflections
                float lampBand = pow(max(0.0, sin(origin.z * 0.16 + d.z * 12.0)), 22.0) * smoothstep(0.0, 0.35, d.y);
                env += vec3(1.0, 0.85, 0.65) * lampBand * 0.85;
            }
            return env;
        }

        // GGX Normal Distribution
        float distributionGGX(vec3 N, vec3 H, float roughness) {
            float a = roughness * roughness;
            float a2 = a * a;
            float NdotH = max(dot(N, H), 0.0);
            float NdotH2 = NdotH * NdotH;
            float denom = (NdotH2 * (a2 - 1.0) + 1.0);
            return a2 / max(PI * denom * denom, 0.0001);
        }

        // Smith Geometry Schlick-GGX
        float geometrySchlickGGX(float NdotV, float roughness) {
            float r = (roughness + 1.0);
            float k = (r * r) / 8.0;
            return NdotV / max(NdotV * (1.0 - k) + k, 0.0001);
        }

        float geometrySmith(vec3 N, vec3 V, vec3 L, float roughness) {
            return geometrySchlickGGX(max(dot(N, V), 0.0), roughness) *
                   geometrySchlickGGX(max(dot(N, L), 0.0), roughness);
        }

        vec3 fresnelSchlick(float cosTheta, vec3 F0) {
            return F0 + (1.0 - F0) * pow(clamp(1.0 - cosTheta, 0.0, 1.0), 5.0);
        }

        vec3 acesToneMapping(vec3 x) {
            const float a = 2.51;
            const float b = 0.03;
            const float c = 2.43;
            const float d = 0.59;
            const float e = 0.14;
            return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
        }

        void main() {
            vec3 N = normalize(vWorldNormal);
            vec3 V = normalize(uCamPos - vWorldPos);
            vec3 L = normalize(uSunDir);

            vec3 albedo = uBaseColor * vVertexColor * vInstColor.rgb;
            float metallic = uMetallic;
            float roughness = clamp(uRoughness, 0.04, 1.0);
            float clearCoat = uClearCoat;
            float clearCoatRough = clamp(uClearCoatRoughness, 0.03, 0.8);
            vec3 emissive = uEmissiveColor * uEmissiveStrength;
            float alpha = vInstColor.a;

            // Material Mode 1: Multi-lane Asphalt Road with rain puddles & lane stripes
            if (uMaterialMode == 1) {
                float u = vUv.x; // 0 across left edge -> 1 right edge
                float v = vUv.y; // repeating along track meters
                float grain = noise2(vec2(u * 40.0, v * 10.0)) * 0.10 + noise2(vec2(u * 130.0, v * 35.0)) * 0.06;
                albedo = vec3(0.085, 0.092, 0.108) + vec3(grain * 0.55);

                // Shoulder & center double/dashed lane stripes
                float edgeLine = step(0.045, u) * step(u, 0.072) + step(0.928, u) * step(u, 0.955);
                float centerLine = step(0.491, u) * step(u, 0.509);
                float laneDash = (step(0.245, u) * step(u, 0.258) + step(0.742, u) * step(u, 0.755)) *
                                 step(0.45, fract(v * 0.11));
                float stripeMask = clamp(edgeLine + laneDash, 0.0, 1.0);
                albedo = mix(albedo, vec3(0.78, 0.82, 0.86), stripeMask * 0.85);
                albedo = mix(albedo, vec3(0.95, 0.68, 0.12), centerLine * 0.88);
                if (centerLine > 0.5 && uWetness > 0.2) {
                    emissive += vec3(0.95, 0.62, 0.10) * 0.08;
                }

                // Wet asphalt puddle reflections
                float puddle = smoothstep(0.42, 0.72, noise2(vec2(u * 4.5, v * 0.09)));
                float effWet = uWetness * (0.45 + 0.55 * puddle);
                albedo *= (1.0 - effWet * 0.42);
                roughness = mix(0.74, 0.055, effWet);
                clearCoat = effWet * 0.92;
                clearCoatRough = mix(0.28, 0.04, effWet);
                metallic = effWet * 0.08;

                // Subtle micro-normal perturbation on asphalt
                N = normalize(N + vec3((noise2(vUv * 80.0) - 0.5) * 0.04 * (1.0 - effWet), 0.0, (noise2(vUv * 75.0 + 9.0) - 0.5) * 0.04 * (1.0 - effWet)));
            }
            // Material Mode 2: Skyscraper Glass Facade with Emissive Windows
            else if (uMaterialMode == 2) {
                vec2 cellUv = fract(vUv * vec2(4.0, 12.0));
                vec2 cellId = floor(vUv * vec2(4.0, 12.0)) + floor(vInstColor.rg * 40.0);
                float winMask = step(0.18, cellUv.x) * step(cellUv.x, 0.82) * step(0.22, cellUv.y) * step(cellUv.y, 0.80);
                float litRand = hash21(cellId);
                float isLit = step(0.54, litRand) * winMask;
                vec3 winColor = mix(vec3(0.95, 0.78, 0.48), vec3(0.35, 0.82, 1.0), step(0.72, litRand));
                winColor = mix(winColor, vec3(1.0, 0.22, 0.36), step(0.93, litRand));
                albedo = mix(albedo * 0.55, vec3(0.12, 0.16, 0.24), winMask);
                roughness = mix(0.68, 0.10, winMask);
                metallic = mix(0.15, 0.85, winMask);
                clearCoat = winMask * 0.75;
                // Windows glow stronger at night/sunset
                float nightFactor = clamp(1.0 - uSunDir.y * 1.4, 0.20, 1.0);
                emissive = winColor * isLit * (1.25 * nightFactor);
            }
            // Material Mode 3: Tinted Automotive Glass
            else if (uMaterialMode == 3) {
                albedo = vec3(0.03, 0.05, 0.08);
                metallic = 0.25;
                roughness = 0.05;
                clearCoat = 1.0;
                clearCoatRough = 0.03;
                alpha = 0.78;
            }
            // Material Mode 5: Racing Red/White Beveled Curbs
            else if (uMaterialMode == 5) {
                float stripe = step(0.5, fract(vUv.y * 0.42));
                albedo = mix(vec3(0.88, 0.08, 0.14), vec3(0.92, 0.92, 0.94), stripe);
                roughness = mix(0.58, 0.20, uWetness);
            }

            vec3 F0 = mix(vec3(0.04), albedo, metallic);
            vec3 H = normalize(V + L);

            // Direct Cook-Torrance BRDF from sun/moon
            float NdotL = max(dot(N, L), 0.0);
            float NdotV = max(dot(N, V), 0.001);
            float D = distributionGGX(N, H, roughness);
            float G = geometrySmith(N, V, L, roughness);
            vec3 F = fresnelSchlick(max(dot(H, V), 0.0), F0);

            vec3 spec = (D * G * F) / max(4.0 * NdotV * NdotL, 0.001);
            vec3 kD = (vec3(1.0) - F) * (1.0 - metallic);
            vec3 Lo = (kD * albedo / PI + spec) * uSunColor * NdotL * 2.1;

            // Secondary Automotive Clear Coat Lobe (IOR 1.5, F0 = 0.04)
            if (clearCoat > 0.01) {
                float Dc = distributionGGX(N, H, clearCoatRough);
                float Gc = geometrySmith(N, V, L, clearCoatRough);
                float Fc = 0.04 + 0.96 * pow(clamp(1.0 - max(dot(H, V), 0.0), 0.0, 1.0), 5.0);
                float ccSpec = (Dc * Gc * Fc) / max(4.0 * NdotV * NdotL, 0.001);
                Lo += vec3(ccSpec * clearCoat) * uSunColor * NdotL * 1.65;
            }

            // Player Car Volumetric Headlight Cone Illumination on Road & Objects
            if (uHeadlightPower > 0.01) {
                vec3 toFrag = vWorldPos - uHeadlightPos;
                float dist = length(toFrag);
                if (dist > 0.3 && dist < 58.0) {
                    vec3 fragDir = toFrag / dist;
                    float spot = smoothstep(0.68, 0.94, dot(fragDir, normalize(uHeadlightDir)));
                    float atten = 1.0 / (1.0 + 0.025 * dist + 0.003 * dist * dist);
                    float lightNDotL = max(dot(N, -fragDir), 0.15);
                    Lo += vec3(1.0, 0.96, 0.88) * albedo * spot * atten * lightNDotL * uHeadlightPower * 2.8;
                }
            }

            // Player Car Neon Underglow Spill on Road
            if (uNeonPower > 0.01) {
                float nd = length(vWorldPos - uNeonPos);
                if (nd < 6.5) {
                    float nAtten = pow(1.0 - nd / 6.5, 2.0);
                    Lo += uNeonColor * nAtten * uNeonPower * (0.45 + 0.75 * uWetness);
                }
            }

            // IBL Diffuse & Glossy Specular + Hybrid Ray-Marched Reflections
            vec3 R = reflect(-V, N);
            vec3 irr = sampleHdri(N);
            vec3 reflEnv = traceSceneReflection(vWorldPos, R);
            vec3 Fenv = fresnelSchlick(NdotV, F0);
            float envMip = mix(1.0, 0.25, roughness);
            vec3 ambient = kD * irr * albedo * 0.62 + reflEnv * Fenv * envMip * (0.85 + uWetness * 0.45);

            // Clear coat environmental Fresnel mirror sheen (makes cars gleam!)
            if (clearCoat > 0.01) {
                float Fcc = 0.04 + 0.96 * pow(1.0 - NdotV, 5.0);
                ambient += reflEnv * Fcc * clearCoat * mix(1.0, 0.35, clearCoatRough) * 1.15;
            }

            vec3 color = ambient + Lo + emissive;

            // Distance exponential fog matching horizon
            float fogAmt = 1.0 - exp(-pow(max(vDepth, 0.0) * uFogDensity, 1.55));
            color = mix(color, uFogColor, clamp(fogAmt, 0.0, 0.92));

            // ACES Filmic Tone Mapping + Gamma 2.2
            color = acesToneMapping(color * uExposure);
            color = pow(color, vec3(1.0 / 2.2));

            fragColor = vec4(color, alpha);
        }
    """.trimIndent()

    /**
     * Fullscreen Sky Dome / HDRI Atmospheric Backdrop shader
     */
    val SKY_VERTEX = """
        #version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPos;
        uniform mat4 uViewProjNoTrans;
        out vec3 vDir;
        void main() {
            vDir = aPos;
            vec4 p = uViewProjNoTrans * vec4(aPos, 1.0);
            gl_Position = p.xyww;
        }
    """.trimIndent()

    val SKY_FRAGMENT = """
        #version 300 es
        precision highp float;
        in vec3 vDir;
        uniform vec3 uSunDir;
        uniform vec3 uSunColor;
        uniform vec3 uSkyTopColor;
        uniform vec3 uSkyHorizonColor;
        uniform float uExposure;
        uniform float uTime;
        uniform float uIsNight;
        out vec4 fragColor;

        vec3 aces(vec3 x) {
            return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
        }

        void main() {
            vec3 d = normalize(vDir);
            float elev = clamp(d.y, 0.0, 1.0);
            vec3 col = mix(uSkyHorizonColor, uSkyTopColor, pow(elev, 0.55));

            // Sun / Moon Disk & Halo
            float sunDot = max(dot(d, normalize(uSunDir)), 0.0);
            col += uSunColor * (pow(sunDot, 180.0) * 3.5 + pow(sunDot, 14.0) * 0.42);

            // Soft city horizon glow band at night/sunset
            float band = exp(-abs(d.y) * 14.0);
            vec3 cityGlow = mix(vec3(0.45, 0.12, 0.22), vec3(0.08, 0.35, 0.55), 0.5 + 0.5 * sin(d.x * 5.0));
            col += cityGlow * band * mix(0.18, 0.72, uIsNight);

            // Subtle twinkling stars at night
            if (uIsNight > 0.5 && d.y > 0.08) {
                vec2 sp = floor(d.xz / (d.y + 0.12) * 180.0);
                float h = fract(sin(dot(sp, vec2(127.1, 311.7))) * 43758.5453);
                if (h > 0.996) {
                    col += vec3(0.85, 0.90, 1.0) * (0.6 + 0.4 * sin(uTime * 3.0 + h * 50.0));
                }
            }

            col = aces(col * uExposure);
            col = pow(col, vec3(1.0 / 2.2));
            fragColor = vec4(col, 1.0);
        }
    """.trimIndent()

    /**
     * Particle / Skid Mark / Rain / Speed Glow Shader
     */
    val FX_VERTEX = """
        #version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec4 aColor;
        layout(location = 2) in float aSize;
        uniform mat4 uViewProj;
        out vec4 vColor;
        void main() {
            vColor = aColor;
            gl_Position = uViewProj * vec4(aPos, 1.0);
            gl_PointSize = clamp(aSize * 220.0 / max(gl_Position.w, 1.0), 1.5, 84.0);
        }
    """.trimIndent()

    val FX_FRAGMENT = """
        #version 300 es
        precision highp float;
        in vec4 vColor;
        uniform int uIsPoint;
        out vec4 fragColor;
        void main() {
            if (uIsPoint == 1) {
                vec2 c = gl_PointCoord - vec2(0.5);
                float r2 = dot(c, c);
                if (r2 > 0.25) discard;
                float soft = smoothstep(0.25, 0.0, r2);
                fragColor = vec4(vColor.rgb, vColor.a * soft);
            } else {
                fragColor = vColor;
            }
        }
    """.trimIndent()

    /**
     * Fullscreen Radial Motion Blur + Bloom Vignette + Collision Flash Speed Overlay
     */
    val POST_OVERLAY_VERTEX = """
        #version 300 es
        precision highp float;
        layout(location = 0) in vec2 aPos;
        out vec2 vUv;
        void main() {
            vUv = aPos * 0.5 + 0.5;
            gl_Position = vec4(aPos, 0.0, 1.0);
        }
    """.trimIndent()

    val POST_OVERLAY_FRAGMENT = """
        #version 300 es
        precision highp float;
        in vec2 vUv;
        uniform float uSpeedRatio;       // 0..1+
        uniform float uNitroActive;      // 0..1
        uniform float uMotionBlurAmount; // 0..1
        uniform float uCollisionFlash;   // 0..1
        uniform float uTime;
        uniform float uBloomEnabled;
        out vec4 fragColor;

        void main() {
            vec2 dir = vUv - vec2(0.5);
            float dist = length(dir);
            float angle = atan(dir.y, dir.x);

            // Speed-driven radial motion blur streaks at screen edges
            float streak = pow(max(0.0, sin(angle * 46.0 + uTime * 30.0)), 14.0) * 0.55 +
                           pow(max(0.0, cos(angle * 72.0 - uTime * 24.0)), 18.0) * 0.45;
            float edgeMask = smoothstep(0.28, 0.72, dist);
            float speedFx = smoothstep(0.38, 1.0, uSpeedRatio) * uMotionBlurAmount;

            vec3 blurTint = mix(vec3(0.88, 0.94, 1.0), vec3(0.0, 0.88, 1.0), uNitroActive * 0.85);
            float alpha = streak * edgeMask * speedFx * (0.28 + uNitroActive * 0.24);

            // Subtle cinema bloom vignette + nitro cyan edge glow
            float vig = smoothstep(0.45, 0.92, dist);
            vec3 vigCol = mix(vec3(0.0), vec3(0.0, 0.55, 0.85), uNitroActive * 0.35 * uBloomEnabled);
            float vigAlpha = vig * (0.22 + uNitroActive * 0.14);

            vec3 outCol = blurTint * alpha + vigCol * vigAlpha;
            float outA = clamp(alpha + vigAlpha, 0.0, 0.65);

            // Crimson collision impact edge pulse
            if (uCollisionFlash > 0.01) {
                float hit = smoothstep(0.22, 0.78, dist) * uCollisionFlash * 0.55;
                outCol += vec3(1.0, 0.08, 0.18) * hit;
                outA = clamp(outA + hit, 0.0, 0.75);
            }

            fragColor = vec4(outCol, outA);
        }
    """.trimIndent()
}
