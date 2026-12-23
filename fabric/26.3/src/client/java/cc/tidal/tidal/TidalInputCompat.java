package cc.tidal.tidal;

import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.sdl.SDLMouse;

final class TidalInputCompat {
    private TidalInputCompat() {}

    static boolean isMouseButtonDown(int button) {
        return button >= 0 && button < 5
                && (SDLMouse.SDL_GetMouseState(null, null) & (1 << button)) != 0;
    }

    static int fromLegacyKeyCode(int keyCode) {
        if (keyCode >= '0' && keyCode <= '9') {
            return switch (keyCode) {
                case '0' -> InputConstants.KEY_0;
                case '1' -> InputConstants.KEY_1;
                case '2' -> InputConstants.KEY_2;
                case '3' -> InputConstants.KEY_3;
                case '4' -> InputConstants.KEY_4;
                case '5' -> InputConstants.KEY_5;
                case '6' -> InputConstants.KEY_6;
                case '7' -> InputConstants.KEY_7;
                case '8' -> InputConstants.KEY_8;
                case '9' -> InputConstants.KEY_9;
                default -> keyCode;
            };
        }
        if (keyCode >= 'A' && keyCode <= 'Z') {
            return switch (keyCode) {
                case 'A' -> InputConstants.KEY_A;
                case 'B' -> InputConstants.KEY_B;
                case 'C' -> InputConstants.KEY_C;
                case 'D' -> InputConstants.KEY_D;
                case 'E' -> InputConstants.KEY_E;
                case 'F' -> InputConstants.KEY_F;
                case 'G' -> InputConstants.KEY_G;
                case 'H' -> InputConstants.KEY_H;
                case 'I' -> InputConstants.KEY_I;
                case 'J' -> InputConstants.KEY_J;
                case 'K' -> InputConstants.KEY_K;
                case 'L' -> InputConstants.KEY_L;
                case 'M' -> InputConstants.KEY_M;
                case 'N' -> InputConstants.KEY_N;
                case 'O' -> InputConstants.KEY_O;
                case 'P' -> InputConstants.KEY_P;
                case 'Q' -> InputConstants.KEY_Q;
                case 'R' -> InputConstants.KEY_R;
                case 'S' -> InputConstants.KEY_S;
                case 'T' -> InputConstants.KEY_T;
                case 'U' -> InputConstants.KEY_U;
                case 'V' -> InputConstants.KEY_V;
                case 'W' -> InputConstants.KEY_W;
                case 'X' -> InputConstants.KEY_X;
                case 'Y' -> InputConstants.KEY_Y;
                case 'Z' -> InputConstants.KEY_Z;
                default -> keyCode;
            };
        }
        return switch (keyCode) {
            case 32 -> InputConstants.KEY_SPACE;
            case 39 -> InputConstants.KEY_APOSTROPHE;
            case 44 -> InputConstants.KEY_COMMA;
            case 45 -> InputConstants.KEY_MINUS;
            case 46 -> InputConstants.KEY_PERIOD;
            case 47 -> InputConstants.KEY_SLASH;
            case 59 -> InputConstants.KEY_SEMICOLON;
            case 61 -> InputConstants.KEY_EQUALS;
            case 91 -> InputConstants.KEY_LBRACKET;
            case 92 -> InputConstants.KEY_BACKSLASH;
            case 93 -> InputConstants.KEY_RBRACKET;
            case 96 -> InputConstants.KEY_GRAVE;
            case 256 -> InputConstants.KEY_ESCAPE;
            case 257 -> InputConstants.KEY_RETURN;
            case 258 -> InputConstants.KEY_TAB;
            case 259 -> InputConstants.KEY_BACKSPACE;
            case 260 -> InputConstants.KEY_INSERT;
            case 261 -> InputConstants.KEY_DELETE;
            case 262 -> InputConstants.KEY_RIGHT;
            case 263 -> InputConstants.KEY_LEFT;
            case 264 -> InputConstants.KEY_DOWN;
            case 265 -> InputConstants.KEY_UP;
            case 266 -> InputConstants.KEY_PAGEUP;
            case 267 -> InputConstants.KEY_PAGEDOWN;
            case 268 -> InputConstants.KEY_HOME;
            case 269 -> InputConstants.KEY_END;
            case 280 -> InputConstants.KEY_CAPSLOCK;
            case 281 -> InputConstants.KEY_SCROLLLOCK;
            case 282 -> InputConstants.KEY_NUMLOCK;
            case 283 -> InputConstants.KEY_PRINTSCREEN;
            case 284 -> InputConstants.KEY_PAUSE;
            case 290 -> InputConstants.KEY_F1;
            case 291 -> InputConstants.KEY_F2;
            case 292 -> InputConstants.KEY_F3;
            case 293 -> InputConstants.KEY_F4;
            case 294 -> InputConstants.KEY_F5;
            case 295 -> InputConstants.KEY_F6;
            case 296 -> InputConstants.KEY_F7;
            case 297 -> InputConstants.KEY_F8;
            case 298 -> InputConstants.KEY_F9;
            case 299 -> InputConstants.KEY_F10;
            case 300 -> InputConstants.KEY_F11;
            case 301 -> InputConstants.KEY_F12;
            case 320 -> InputConstants.KEY_NUMPAD0;
            case 321 -> InputConstants.KEY_NUMPAD1;
            case 322 -> InputConstants.KEY_NUMPAD2;
            case 323 -> InputConstants.KEY_NUMPAD3;
            case 324 -> InputConstants.KEY_NUMPAD4;
            case 325 -> InputConstants.KEY_NUMPAD5;
            case 326 -> InputConstants.KEY_NUMPAD6;
            case 327 -> InputConstants.KEY_NUMPAD7;
            case 328 -> InputConstants.KEY_NUMPAD8;
            case 329 -> InputConstants.KEY_NUMPAD9;
            case 330 -> InputConstants.KEY_PERIOD;
            case 331 -> InputConstants.KEY_NUMPADENTER;
            case 332 -> InputConstants.KEY_EQUALS;
            case 340 -> InputConstants.KEY_LSHIFT;
            case 341 -> InputConstants.KEY_LCONTROL;
            case 342 -> InputConstants.KEY_LALT;
            case 343 -> InputConstants.KEY_LGUI;
            case 344 -> InputConstants.KEY_RSHIFT;
            case 345 -> InputConstants.KEY_RCONTROL;
            case 346 -> InputConstants.KEY_RALT;
            case 347 -> InputConstants.KEY_RGUI;
            default -> keyCode;
        };
    }

    static boolean isKeyDown(int keyCode) {
        return InputConstants.isKeyDown(keyCode);
    }
}
