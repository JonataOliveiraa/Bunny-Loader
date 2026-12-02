sampler uImage0 : register(s0);
sampler uImage1 : register(s1);
sampler uImage2 : register(s2);
sampler uImage3 : register(s3);
float3 uColor;
float uOpacity;
int uCount;
bool uFlip;
float2 uScreenResolution;

float4 UV(float2 coords : TEXCOORD0, float4 sampleColor : COLOR0) : COLOR0
{
    float4 c = tex2D(uImage0, coords);
    return float4(coords.x, coords.y, 0, 1) * c.a;
}

float4 Tint(float2 coords : TEXCOORD0, float4 sampleColor : COLOR0) : COLOR0
{
    float4 c = tex2D(uImage0, coords);
    return float4(c.rgb * uColor, c.a) * sampleColor * uOpacity;
}

float4 Dissolve(float2 coords : TEXCOORD0, float4 sampleColor : COLOR0) : COLOR0
{
    float4 c = tex2D(uImage0, coords);
    float n = tex2D(uImage1, coords).r;
    if (n > uOpacity * 1.1)
        return 0;
    if (n > uOpacity)
        return float4(1, 105.0 / 255, 180.0 / 255, 1);
    return c;
}

float4 Invert(float2 coords : TEXCOORD0, float4 sampleColor : COLOR0) : COLOR0
{
    float4 c = tex2D(uImage0, coords);
    return float4(c.a - c.rgb * uColor, c.a) * uOpacity;
}

float4 Layers(float2 coords : TEXCOORD0, float4 sampleColor : COLOR0) : COLOR0
{
    float4 c = tex2D(uImage0, coords);
    return float4(tex2D(uImage1, coords).r, tex2D(uImage2, coords).r, tex2D(uImage3, coords).r, 1) * c.a;
}

float4 Loops3(float2 coords : TEXCOORD0, float4 sampleColor : COLOR0) : COLOR0
{
    float4 c = tex2D(uImage0, coords);
    float4 color = float4(0, 0, 0, 1);
    [loop]
    for (int i = 0; i < uCount; i++)
        color.r += 0.125;
    [branch]
    if (uFlip)
    {
        [loop]
        for (int k = 0; k < uCount; k++)
            color.g += 0.25;
    }
    return color * c.a;
}

float4 Position3(float2 coords : TEXCOORD0, float2 position : VPOS) : COLOR0
{
    float4 c = tex2D(uImage0, coords);
    return float4(position / uScreenResolution, 0, 1) * c.a;
}

technique Technique1
{
    pass UV
    {
        PixelShader = compile ps_2_0 UV();
    }
    pass Tint
    {
        PixelShader = compile ps_2_0 Tint();
    }
    pass Dissolve
    {
        PixelShader = compile ps_2_0 Dissolve();
    }
    pass Layers
    {
        PixelShader = compile ps_2_0 Layers();
    }
}

technique Inverted
{
    pass Invert
    {
        PixelShader = compile ps_2_0 Invert();
    }
}

technique Model3
{
    pass Loops3
    {
        PixelShader = compile ps_3_0 Loops3();
    }
    pass Position3
    {
        PixelShader = compile ps_3_0 Position3();
    }
}
