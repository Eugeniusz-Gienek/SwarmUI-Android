package io.github.eugeniusz_gienek.swarmui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.LinearLayout;

import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Media;
import io.github.eugeniusz_gienek.swarmui.swarm.Scale;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Paints over the part of a picture that should be made anew. */
final class MaskPage extends Page {
    private final Media under, old;
    private final Consumer<Media> then;
    private Board board;

    MaskPage(MainActivity activity, Media under, Media old, Consumer<Media> then) {
        super(activity);
        this.under = under;
        this.old = old;
        this.then = then;
    }

    @Override
    View make() {
        LinearLayout page = Ui.column(activity);
        page.addView(top(text(R.string.paint_mask), true,
                Ui.iconButton(activity, R.drawable.ic_undo, R.string.undo, () -> board.undo()),
                Ui.iconButton(activity, R.drawable.ic_delete, R.string.clear, () -> board.clear()),
                Ui.iconButton(activity, R.drawable.ic_check, R.string.done, this::done)));
        LinearLayout words = Ui.column(activity);
        words.setPadding(dp(16), 0, dp(16), dp(8));
        words.addView(Ui.quiet(activity, text(R.string.mask_words)));
        page.addView(words);
        board = new Board(activity);
        page.addView(board, new LinearLayout.LayoutParams(Ui.FULL, 0, 1));
        LinearLayout tools = Ui.row(activity);
        tools.setPadding(dp(12), dp(6), dp(12), dp(6));
        LinearLayout chips = Ui.row(activity);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            chips.removeAllViews();
            Ui.addChip(chips, Ui.withIcon(Ui.chip(activity, text(R.string.brush), !board.erasing, () -> {
                board.erasing = false;
                fill[0].run();
            }), R.drawable.ic_brush, board.erasing ? R.color.ink : R.color.on_accent));
            Ui.addChip(chips, Ui.withIcon(Ui.chip(activity, text(R.string.eraser), board.erasing, () -> {
                board.erasing = true;
                fill[0].run();
            }), R.drawable.ic_eraser, board.erasing ? R.color.on_accent : R.color.ink));
        };
        fill[0].run();
        tools.addView(chips);
        View size = new Slider(activity, new Scale(0, 100, 0, 100, 1), 30, at -> board.size((int) Math.round(at)), () -> { }).plain();
        size.setContentDescription(text(R.string.brush_size));
        tools.addView(size, Ui.rest());
        page.addView(tools);
        load();
        return page;
    }

    private void load() {
        Api api = swarm.api;
        Work.run(() -> new Bitmap[]{read(api, under), old == null ? null : read(api, old)}, both -> {
            if (both[0] == null) {
                Ui.say(activity, R.string.cant_read_file);
                activity.close(this);
                return;
            }
            board.picture(both[0], both[1]);
        }, e -> {
            Ui.say(activity, TroubleWords.title(activity, e));
            activity.close(this);
        });
    }

    private Bitmap read(Api api, Media media) throws java.io.IOException {
        File file = media.file != null ? media.file : Pictures.get(activity).fetch(api, Pictures.address(api, api.view(media.path, true)), null, null);
        return Pictures.decode(file, 2048);
    }

    private void done() {
        Bitmap mask = board.result();
        if (mask == null) {
            then.accept(null);
            activity.close(this);
            return;
        }
        Work.run(() -> Inputs.write(activity, mask, text(R.string.mask)), media -> {
            then.accept(media);
            activity.close(this);
        }, e -> Ui.say(activity, text(R.string.not_saved, e.getMessage())));
    }

    @Override
    boolean back() {
        if (board == null || !board.touched) return false;
        Sheet.ask(activity, text(R.string.leave_mask), null, text(R.string.leave), () -> activity.close(this));
        return true;
    }

    /** One finger paints, two fingers move and zoom. */
    private static final class Board extends View {
        private Bitmap picture, mask;
        private Canvas on;
        private final List<Bitmap> before = new ArrayList<>();
        private final Matrix place = new Matrix(), back = new Matrix();
        private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG), veil = new Paint(), plain = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Path path = new Path();
        private final ScaleGestureDetector pinch;
        private float size, lastX, lastY, middleX, middleY;
        private boolean moving, painting;
        boolean erasing, touched;

        Board(Context c) {
            super(c);
            brush.setStyle(Paint.Style.STROKE);
            brush.setStrokeCap(Paint.Cap.ROUND);
            brush.setStrokeJoin(Paint.Join.ROUND);
            brush.setColor(Color.WHITE);
            veil.setColor(c.getColor(R.color.accent));
            veil.setAlpha(150);
            size(30);
            pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(ScaleGestureDetector d) {
                    float by = d.getScaleFactor();
                    float[] values = new float[9];
                    place.getValues(values);
                    float now = values[Matrix.MSCALE_X] * by;
                    if (now < 0.05f || now > 40) return true;
                    place.postScale(by, by, d.getFocusX(), d.getFocusY());
                    invalidate();
                    return true;
                }
            });
        }

        void size(int at) {
            size = Ui.dp(getContext(), 4) + Ui.dp(getContext(), 90) * (at / 100f) * (at / 100f);
        }

        void picture(Bitmap picture, Bitmap old) {
            this.picture = picture;
            // Only how much is masked counts, so one byte for each point is enough
            mask = Bitmap.createBitmap(picture.getWidth(), picture.getHeight(), Bitmap.Config.ALPHA_8);
            on = new Canvas(mask);
            if (old != null) {
                int width = mask.getWidth();
                Bitmap scaled = Bitmap.createScaledBitmap(old, width, mask.getHeight(), true);
                int[] row = new int[width];
                Bitmap line = Bitmap.createBitmap(width, 1, Bitmap.Config.ARGB_8888);
                for (int y = 0; y < mask.getHeight(); y++) {
                    scaled.getPixels(row, 0, width, 0, y, width, 1);
                    for (int x = 0; x < width; x++) row[x] = Color.red(row[x]) << 24;
                    line.setPixels(row, 0, width, 0, 0, width, 1);
                    on.drawBitmap(line, 0, y, null);
                }
            }
            fit();
        }

        private void fit() {
            if (picture == null || getWidth() == 0) return;
            float scale = Math.min((float) getWidth() / picture.getWidth(), (float) getHeight() / picture.getHeight());
            place.setScale(scale, scale);
            place.postTranslate((getWidth() - picture.getWidth() * scale) / 2, (getHeight() - picture.getHeight() * scale) / 2);
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            super.onSizeChanged(w, h, oldW, oldH);
            fit();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (picture == null) return;
            canvas.drawBitmap(picture, place, plain);
            canvas.drawBitmap(mask, place, veil);
        }

        private void remember() {
            before.add(mask.copy(Bitmap.Config.ALPHA_8, false));
            if (before.size() > 12) before.remove(0).recycle();
        }

        void undo() {
            if (before.isEmpty()) return;
            mask.eraseColor(0);
            on.drawBitmap(before.remove(before.size() - 1), 0, 0, null);
            invalidate();
        }

        void clear() {
            if (mask == null) return;
            remember();
            mask.eraseColor(0);
            touched = true;
            invalidate();
        }

        /** White where it's painted, black elsewhere. Null if nothing is. */
        Bitmap result() {
            if (mask == null) return null;
            Bitmap result = Bitmap.createBitmap(mask.getWidth(), mask.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(result);
            canvas.drawColor(Color.BLACK);
            Paint white = new Paint();
            white.setColor(Color.WHITE);
            canvas.drawBitmap(mask, 0, 0, white);
            Bitmap small = Bitmap.createScaledBitmap(result, 64, 64, true);
            boolean any = false;
            for (int y = 0; y < 64 && !any; y++) for (int x = 0; x < 64 && !any; x++) any = Color.red(small.getPixel(x, y)) > 2;
            result.setHasAlpha(false);
            return any ? result : null;
        }

        @SuppressLint("ClickableViewAccessibility") // Painting isn't clicking
        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (picture == null) return true;
            pinch.onTouchEvent(event);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    moving = false;
                    painting = true;
                    remember();
                    path.reset();
                    point(event.getX(), event.getY(), true);
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    // The second finger comes a moment later, so what the first one has painted wasn't meant
                    if (painting) undo();
                    painting = false;
                    moving = true;
                    middle(event);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (moving && event.getPointerCount() > 1) {
                        float x = middleX, y = middleY;
                        middle(event);
                        place.postTranslate(middleX - x, middleY - y);
                        invalidate();
                    } else if (painting) {
                        for (int i = 0; i < event.getHistorySize(); i++) point(event.getHistoricalX(i), event.getHistoricalY(i), false);
                        point(event.getX(), event.getY(), false);
                    }
                    break;
                case MotionEvent.ACTION_POINTER_UP:
                    if (event.getPointerCount() > 2) middle(event);
                    break;
                case MotionEvent.ACTION_CANCEL:
                    if (painting) undo();
                    painting = false;
                    break;
                default:
            }
            return true;
        }

        private void middle(MotionEvent event) {
            middleX = (event.getX(0) + event.getX(1)) / 2;
            middleY = (event.getY(0) + event.getY(1)) / 2;
        }

        private void point(float x, float y, boolean first) {
            place.invert(back);
            float[] at = {x, y};
            back.mapPoints(at);
            brush.setStrokeWidth(back.mapRadius(size));
            brush.setXfermode(erasing ? new PorterDuffXfermode(PorterDuff.Mode.CLEAR) : null);
            if (first) {
                on.drawPoint(at[0], at[1], brush);
            } else {
                path.reset();
                path.moveTo(lastX, lastY);
                path.lineTo(at[0], at[1]);
                on.drawPath(path, brush);
            }
            lastX = at[0];
            lastY = at[1];
            touched = true;
            invalidate();
        }
    }
}
