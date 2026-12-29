package ch.lkm.soorsi;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Shader;

/** Theme artwork for the keyboard and its chooser. */
final class KeyArt {
    enum Face { WORD, LETTER, DIGIT, CONTROL, ACTION, SPACE, CLIP }
    /** What the strip above the keys holds, and so where its artwork has room. */
    enum Strip { SAMPLE, WORDS, ACTIONS }
    /** Free ends of the strip in dp: the clipboard button on the left, a sticker on the right. */
    static final int TOOLS = 40, STICKER = 34;

    private static final int INK = 0xff151330, PAPER = 0xfffffae9, PINK = 0xffff61b5,
            JADE = 0xff35eddf, YELLOW = 0xffffdf36;
    private static final int BONE = 0xfffffade, VOID = 0xff180e2f, SLIME = 0xffbdff32;
    private static final int NIGHT = 0xff180f3c, ICE = 0xff79f6ff, ROSE = 0xffff6bb0;
    private static final int PLUM = 0xff66194b;
    private static final int[] CANDY = {0xffffbddb, 0xffffd1a2, 0xfffdf599, 0xffadffed, 0xffd9ccff};
    private static final int[] PRINT = {YELLOW, JADE, PINK, YELLOW, JADE};

    final KeyTheme theme;
    final int background;
    private final float density;
    private final Context context;
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private static Bitmap cachedSkull;

    private final Bitmap skull;
    private final Paint pixels = new Paint();
    private final Rect dst = new Rect();
    private final LinearGradient sun;

    KeyArt(Context context, KeyTheme theme) {
        this.context = context;
        this.theme = theme;
        density = context.getResources().getDisplayMetrics().density;
        background = switch (theme) {
            case MEMPHIS -> PAPER;
            case SKULL -> VOID;
            case SUNSET -> NIGHT;
            case BUBBLEGUM -> 0xffffbadc;
            case CLASSIC -> context.getColor(R.color.bed);
        };
        if (theme == KeyTheme.SKULL) {
            if (cachedSkull == null) {
                cachedSkull = BitmapFactory.decodeResource(context.getResources(), R.drawable.skull);
            }
            skull = cachedSkull;
        } else {
            skull = null;
        }
        pixels.setFilterBitmap(false);
        sun = new LinearGradient(0, -17, 0, 17, 0xffffe16a, 0xffff337b, Shader.TileMode.CLAMP);
    }

    int ink(Face face) {
        return switch (theme) {
            case MEMPHIS -> INK;
            case SKULL -> switch (face) {
                case DIGIT -> SLIME;
                case ACTION, SPACE -> VOID;
                default -> BONE;
            };
            case SUNSET -> switch (face) {
                case ACTION, SPACE -> NIGHT;
                case DIGIT, CONTROL -> ICE;
                default -> 0xfffff6ff;
            };
            case BUBBLEGUM -> face == Face.ACTION ? 0xffffffff : PLUM;
            case CLASSIC -> context.getColor(face == Face.ACTION ? R.color.on_lake : R.color.ink);
        };
    }

    // All vector drawing coordinates below are dp. The skull is snapped separately in physical pixels.
    // Each end of the space bar needs room for its sticker beside the label. Below that the
    // decorations would crowd the word, so the cap stays plain.
    static boolean roomForStickers(int width, int label, float density) {
        return width - label >= 68 * density;
    }

    /** Semi-transparent pressed tint matching this theme, for picker swatches. */
    int pressedTint() {
        int color = switch (theme) {
            case CLASSIC -> context.getColor(R.color.pressed);
            case MEMPHIS -> JADE;
            case SKULL -> 0xff65379a;
            case SUNSET -> 0xff692e9c;
            case BUBBLEGUM -> 0xfffff5fc;
        };
        return (color & 0x00ffffff) | 0x22000000;
    }

    void cap(Canvas c, int width, int height, Face face, int index, boolean down, boolean decorated) {
        if (face == Face.WORD && !down) return;
        c.save();
        c.scale(density, density);
        float w = width / density, h = height / density;
        if (face == Face.WORD) {
            box(c, 1, 1, w-1, h-1, 7, switch (theme) {
                case CLASSIC -> context.getColor(R.color.pressed);
                case MEMPHIS -> JADE;
                case SKULL -> 0xff65379a;
                case SUNSET -> 0xff692e9c;
                case BUBBLEGUM -> 0xfffff5fc;
            });
        } else switch (theme) {
            case MEMPHIS -> {
                int fill = switch (face) {
                    case DIGIT -> PRINT[index / 2];
                    case CONTROL -> JADE;
                    case ACTION -> PINK;
                    case SPACE -> YELLOW;
                    default -> 0xffffffff;
                };
                float y = down ? 2 : 0;
                box(c, 2, 3+y, w-1, h-1, 6, INK);
                box(c, 1, 2+y, w-2, h-3+y, 6, INK);
                box(c, 2.6f, 3.6f+y, w-3.6f, h-4.6f+y, 4.4f, down ? 0xffffafcc : fill);
                if (face == Face.SPACE && decorated) {
                    zigzag(c, 9, h/2, INK);
                    checker(c, w-28, h/2-6, 4, 5, 3, INK);
                }
            }
            case SKULL -> {
                int fill = switch (face) {
                    case ACTION -> SLIME;
                    case SPACE -> 0xffc4a2ff;
                    case CONTROL -> 0xff6b3c98;
                    case DIGIT -> 0xff28203e;
                    default -> 0xff443067;
                };
                int edge = face == Face.ACTION ? 0xff68ad48 : 0xff2b184b;
                float t = down ? 5 : 2;
                box(c, 1.5f, t, w-1.5f, h-1, 4, edge);
                box(c, 1.5f, t, w-1.5f, h-(down ? 2 : 5), 4,
                        down && face != Face.ACTION && face != Face.SPACE ? 0xff822178 : fill);
                box(c, 4, t, w-4, t+1.6f, 0, 0x44ffffff);
                if (face == Face.SPACE && decorated) {
                    checker(c, 6, h/2-7, 4, 4, 3, VOID);
                    checker(c, w-22, h/2-7, 4, 4, 3, VOID);
                }
            }
            case SUNSET -> {
                int fill = switch (face) {
                    case ACTION -> ICE;
                    case SPACE -> ROSE;
                    case CONTROL -> 0xff3f206b;
                    case DIGIT -> 0xff21154e;
                    default -> 0xff352263;
                };
                box(c, 2, 2, w-2, h-2, 6, down ? ICE : face == Face.DIGIT ? 0xff327ba0 : 0xff9851cc);
                box(c, 3, 3, w-3, h-(down ? 3 : 5), 5,
                        down && face != Face.ACTION && face != Face.SPACE ? 0xff56267d : fill);
                if (face == Face.SPACE && decorated) {
                    for (int i = 0; i < 3; i++) {
                        slash(c, 9+i*6, h/2+7, NIGHT);
                        slash(c, w-28+i*6, h/2+7, NIGHT);
                    }
                }
            }
            case BUBBLEGUM -> {
                int fill = switch (face) {
                    case ACTION -> 0xffab175c;
                    case SPACE -> 0xffffedfa;
                    case CONTROL -> 0xffbafbf3;
                    case DIGIT -> CANDY[index / 2];
                    default -> 0xfffff7fc;
                };
                float r = Math.min(15, w/2-2), y = down ? 3 : 0;
                box(c, 1.5f, 2+y, w-1.5f, h-1, r, 0xffc45793);
                box(c, 1.5f, 2+y, w-1.5f, h-4+y, r, down && face != Face.ACTION ? 0xffffe37e : fill);
                box(c, w*.32f, 4+y, w*.68f, 6.5f+y, 2, 0x9affffff);
                if (face == Face.SPACE && decorated) {
                    heart(c, 17, h/2-1, 8);
                    heart(c, w-17, h/2-1, 8);
                }
            }
            case CLASSIC -> {
                int fill = switch (face) {
                    case ACTION -> R.color.lake;
                    case CONTROL -> R.color.control;
                    default -> R.color.key;
                };
                float d = down ? 0 : 2;
                box(c, d, d+1, w-d, h-d-1, 8,
                        context.getColor(down && face != Face.ACTION ? R.color.pressed : fill));
            }
        }
        c.restore();
    }

    // Lighter copies of the next key across the split, with the same case as the real key.
    void echo(Canvas c, int x, int y, int w, int h, CharSequence label, boolean down) {
        int ink = ink(Face.WORD);
        float inset = Math.min(w * .08f, 3 * density), r = Math.min(w * .3f, 8 * density);
        hint.setColor(ink);
        hint.setAlpha(down ? 255 : 24);
        c.drawRoundRect(x + inset, y + inset, x + w - inset, y + h - inset, r, r, hint);
        hint.setColor(down ? background : ink);
        if (!down) hint.setAlpha(theme == KeyTheme.BUBBLEGUM ? 230 : 195);
        hint.setTextAlign(Paint.Align.CENTER);
        hint.setTextSize(Math.min(Math.min(h * .48f, w * .8f),
                16 * context.getResources().getDisplayMetrics().scaledDensity));
        c.drawText(label, 0, label.length(), x + w/2f,
                y + (h - hint.ascent() - hint.descent())/2, hint);
    }

    // Between the lighter keys of a narrow split there is only room for the cursor itself.
    void trackpad(Canvas c, int width, int height, boolean dots, boolean arrows,
            boolean moving, boolean selecting, boolean lines) {
        float w = width / density, h = height / density;
        c.save();
        c.translate(width/2f, height/2f);
        c.scale(density, density);
        int ink = ink(Face.WORD);
        if (dots) {
            int cols = Math.min(7, (int)((w/2 - 56) / 10));
            int rows = Math.min(9, (int)((h/2 - 12) / 10));
            for (int i = -cols; i <= cols; ++i) {
                for (int j = -rows; j <= rows; ++j) {
                    if (Math.abs(j) <= 2 && Math.abs(i) <= 3) continue;
                    circle(c, i*10, j*10, 1.15f, (ink & 0xffffff) | (moving ? 0x66000000 : 0x30000000));
                }
            }
        }
        float scale = Math.min(1, w / 52);
        c.scale(scale, scale);
        int accent = switch (theme) {
            case MEMPHIS -> PINK;
            case SKULL -> SLIME;
            case BUBBLEGUM -> 0xffab175c;
            case SUNSET -> ICE;
            case CLASSIC -> context.getColor(R.color.lake);
        };
        if (selecting) box(c, -8, -9, 8, 9, 2, accent);
        int mark = moving && !selecting ? accent : ink;
        for (int side = -1; arrows && side <= 1; side += 2) {
            c.save();
            c.scale(side, 1);
            shape(c, ink, 15,-5, 18,-5, 23,0, 18,5, 15,5, 20,0);
            c.restore();
            if (lines) {
                c.save();
                c.scale(1, side);
                shape(c, ink, -5,15, 0,20, 5,15, 5,18, 0,23, -5,18);
                c.restore();
            }
        }
        for (int x = selecting ? -8 : 0; x <= 8; x += 16) {
            box(c, x-1.4f, -9, x+1.4f, 9, 1, mark);
            box(c, x-4.5f, -10, x+4.5f, -7.5f, 1, mark);
            box(c, x-4.5f, 7.5f, x+4.5f, 10, 1, mark);
        }
        c.restore();
    }

    // Reserve the middle of each prediction slot for text, even when the art is dense.
    // The clipboard button replaces the left sticker, and the editing icons need both ends.
    void banner(Canvas c, int width, int height, Strip strip) {
        if (height <= 0 || theme == KeyTheme.CLASSIC) return;
        float w = width/density, h = height/density;
        boolean words = strip == Strip.WORDS;
        int first = strip == Strip.SAMPLE ? 0 : words ? 1 : 2;
        float slot = (w - TOOLS - STICKER) / 3;
        c.save();
        c.clipRect(0, 0, width, height);
        c.scale(density, density);
        switch (theme) {
            case MEMPHIS -> {
                for (int side = 0; side < 2; side++) {
                    c.save();
                    if (side == 1) { c.translate(w, h); c.rotate(180); }
                    if (side >= first) {
                        shape(c, INK, 2, 5, 27, 10, 10, 31);
                        shape(c, side == 0 ? PINK : JADE, 4, 7, 24, 11, 11, 27);
                        circle(c, 22, h-11, 7, INK);
                        circle(c, 22, h-11, 5, YELLOW);
                        circle(c, 22, h-11, 2, PAPER);
                    }
                    if (strip != Strip.ACTIONS) {
                        checker(c, w*.22f, 1, 3, 6, 2, INK);
                        zigzag(c, w*.38f, h-5, side == 0 ? PINK : 0xff137a83);
                    }
                    c.restore();
                }
            }
            case SKULL -> {
                for (int i = 1; words && i < 3; i++) {
                    float x = TOOLS + i * slot;
                    shape(c, SLIME, x+1, h/2-9, x-5, h/2+1, x-1, h/2+1, x-3, h/2+9,
                            x+5, h/2-2, x+1, h/2-2);
                }
                checker(c, 0, h-4, 4, (int)(w/4)+1, 1, 0xff683ca0);
            }
            case SUNSET -> {
                for (int i = 0; i < w; i += 17) {
                    circle(c, i, (i*13)%9+1, .9f, 0xfff3cfff);
                }
                for (int side = first; side < 2; side++) {
                    c.save();
                    if (side == 1) { c.translate(w, 0); c.scale(-1, 1); }
                    c.translate(14, h*.53f);
                    pen.setShader(sun);
                    c.drawCircle(0, 0, 16, pen);
                    pen.setShader(null);
                    for (int i = 0; i < 4; i++) box(c, -16, i*4-1, 16, i*4+i*.5f, 0, NIGHT);
                    c.restore();
                }
                for (float x = -15; x < w; x+=68) {
                    shape(c, 0xff9744bf, x, h, x+18, h-12, x+28, h-5, x+42, h-9, x+68, h);
                    shape(c, 0xff392279, x, h, x+18, h-10, x+26, h-4, x+44, h-7, x+68, h);
                }
                box(c, 0, h-2, w, h, 0, ROSE);
            }
            case BUBBLEGUM -> {
                for (int side = first; side < 2; side++) {
                    c.save();
                    if (side == 1) { c.translate(w, 0); c.scale(-1, 1); }
                    heart(c, 15, h/2, 12);
                    circle(c, 26, 7, 4, 0xfffffcbb);
                    circle(c, 5, h-6, 3, 0xffffffff);
                    c.restore();
                }
                for (int i = 1; words && i < 3; i++) circle(c, TOOLS + i * slot, h/2, 3, 0xffffffff);
            }
            default -> { }
        }
        c.restore();
        if (skull == null) return;
        int scale = Math.max(1, (int)(Math.min(height-4*density, STICKER*density)/skull.getWidth()));
        int size = scale * skull.getWidth(), y = (height-size)/2, margin = Math.round(density);
        for (int side = first; side < 2; side++) {
            int x = side == 0 ? margin : width-size-margin;
            dst.set(x, y, x+size, y+size);
            c.drawBitmap(skull, null, dst, pixels);
        }
    }

    private void box(Canvas c, float l, float t, float r, float b, float radius, int color) {
        pen.setColor(color);
        c.drawRoundRect(l, t, r, b, radius, radius, pen);
    }

    private void circle(Canvas c, float x, float y, float r, int color) {
        pen.setColor(color);
        c.drawCircle(x,y,r,pen);
    }

    private void shape(Canvas c, int color, float... coords) {
        path.rewind();
        path.moveTo(coords[0], coords[1]);
        for (int i=2; i<coords.length; i+=2) path.lineTo(coords[i], coords[i+1]);
        path.close();
        pen.setColor(color);
        c.drawPath(path, pen);
    }

    private void checker(Canvas c, float x, float y, int s, int cols, int rows, int color) {
        for (int j=0; j<rows; j++) {
            for (int i=j%2; i<cols; i+=2) box(c, x+i*s, y+j*s, x+(i+1)*s, y+(j+1)*s, 0, color);
        }
    }

    private void zigzag(Canvas c, float x, float y, int color) {
        shape(c, color, x, y+2, x+5,y-4, x+10,y+1, x+15,y-4, x+21,y+2, x+19,y+4,
                x+15,y, x+10,y+5, x+5,y, x+2,y+4);
    }

    private void slash(Canvas c, float x, float y, int color) {
        shape(c, color, x, y, x+6,y-16, x+10,y-16, x+4,y);
    }

    private void heart(Canvas c, float x, float y, float r) {
        c.save();
        c.translate(x, y);
        c.scale(r/10, r/10);
        path.rewind();
        path.moveTo(0,9);
        path.cubicTo(-20,-4, -5,-14, 0,-6);
        path.cubicTo(5,-14, 20,-4, 0,9);
        pen.setColor(0xffdf206c);
        c.drawPath(path, pen);
        box(c,-6,-6,-2,-4,1,0xffffebfb);
        c.restore();
    }
}
