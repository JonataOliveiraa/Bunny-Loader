namespace Microsoft.Xna.Framework.Graphics;

public partial struct Viewport
{
    public Viewport(int x, int y, int width, int height)
    {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        minDepth = 0f;
        maxDepth = 1f;
    }

    public Viewport(Rectangle bounds) : this(bounds.X, bounds.Y, bounds.Width, bounds.Height) { }

    public override readonly string ToString() =>
        $"{{X:{x} Y:{y} Width:{width} Height:{height} MinDepth:{minDepth} MaxDepth:{maxDepth}}}";
}
