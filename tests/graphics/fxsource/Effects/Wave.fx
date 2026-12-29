#include "Shared/Wave.fxh"

float uTime;
int uSteps;

float4 Main(float2 uv : TEXCOORD0) : COLOR0
{
    return Wave(uv, uTime, uSteps);
}

technique Technique1
{
    pass Wave
    {
        PixelShader = compile ps_3_0 Main();
    }
}
