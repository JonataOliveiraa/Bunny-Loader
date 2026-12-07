namespace Microsoft.Xna.Framework.Input;

public partial struct MouseState
{
    public MouseState(
        int x, int y, int scrollWheel,
        ButtonState leftButton, ButtonState middleButton, ButtonState rightButton,
        ButtonState xButton1, ButtonState xButton2)
    {
        _x = x;
        _y = y;
        _scrollWheelValue = scrollWheel;
        _leftButton = leftButton;
        _middleButton = middleButton;
        _rightButton = rightButton;
        _xButton1 = xButton1;
        _xButton2 = xButton2;
    }

    public override readonly string ToString()
    {
        string buttons = "";
        if (_leftButton == ButtonState.Pressed) buttons = "Left";
        if (_rightButton == ButtonState.Pressed) buttons += (buttons.Length > 0 ? " " : "") + "Right";
        if (_middleButton == ButtonState.Pressed) buttons += (buttons.Length > 0 ? " " : "") + "Middle";
        if (_xButton1 == ButtonState.Pressed) buttons += (buttons.Length > 0 ? " " : "") + "XButton1";
        if (_xButton2 == ButtonState.Pressed) buttons += (buttons.Length > 0 ? " " : "") + "XButton2";
        if (buttons.Length == 0) buttons = "None";

        return $"[MouseState X={_x}, Y={_y}, Buttons={buttons}, Wheel={_scrollWheelValue}]";
    }
}
