#ifndef BL_LOOPS
#define BL_LOOPS

float4 Loops(float2 coords : TEXCOORD0) : COLOR0
{
    float sum = 0;
    [loop]
    for (int i = 0; i < uCount; i++)
        sum += 0.125;
    float4 color = float4(sum, 0, uColor.b, 1);
    [branch]
    if (uFlip)
    {
        [loop]
        for (int k = 0; k < uCount; k++)
            color.g += 0.25;
    }
    return color;
}

#endif
