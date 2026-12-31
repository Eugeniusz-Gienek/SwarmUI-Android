package io.github.eugeniusz_gienek.swarmui;

import android.Manifest;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import io.github.eugeniusz_gienek.swarmui.net.Trouble;
import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Json;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Everything SwarmUI has made so far, straight from the server's history. */
final class GalleryPage extends Page {
    private static final int DEPTH = 10;
    private static final String STARRED = "Starred";

    private LinearLayout header, folders, notes;
    private View strip;
    private GridView grid;
    private Rows<Shot> rows;
    private EditText search;
    private final List<Shot> shots = new ArrayList<>();
    private List<String> inside = new ArrayList<>();
    private final Set<Shot> chosen = new LinkedHashSet<>();
    private String folder = "", wanted = "", sort = "Date";
    private Api loaded;
    private int finished, turn;
    private boolean loading, searching;
    private Trouble trouble;

    GalleryPage(MainActivity activity) {
        super(activity);
    }

    @Override
    View make() {
        LinearLayout page = Ui.column(activity);
        header = Ui.column(activity);
        page.addView(header);
        folders = Ui.row(activity);
        folders.setPadding(dp(12), dp(2), dp(12), dp(8));
        strip = Ui.strip(activity, folders);
        page.addView(strip);
        notes = Ui.column(activity);
        notes.setPadding(dp(16), 0, dp(16), 0);
        page.addView(notes);
        grid = new GridView(activity);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(dp(across()));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setHorizontalSpacing(dp(4));
        grid.setVerticalSpacing(dp(4));
        grid.setPadding(dp(4), 0, dp(4), dp(8));
        grid.setClipToPadding(false);
        grid.setSelector(new ColorDrawable(0));
        rows = new Rows<>(shots, this::cell);
        grid.setAdapter(rows);
        page.addView(grid, new LinearLayout.LayoutParams(Ui.FULL, 0, 1));
        fillHeader();
        return page;
    }

    /** How wide a picture is at least. With more room they're bigger, not only more. */
    private int across() {
        return activity.getResources().getConfiguration().screenWidthDp >= 600 ? 168 : 112;
    }

    @Override
    void resized() {
        if (grid != null) grid.setColumnWidth(dp(across()));
    }

    private void fillHeader() {
        header.removeAllViews();
        if (!chosen.isEmpty()) {
            LinearLayout row = Ui.row(activity);
            row.setPadding(dp(4), dp(4), dp(4), dp(4));
            row.addView(Ui.iconButton(activity, R.drawable.ic_close, R.string.cancel, this::none));
            row.addView(Ui.bold(activity, String.valueOf(chosen.size()), 20), Ui.rest());
            if (swarm.may("user_star_images")) row.addView(Ui.iconButton(activity, R.drawable.ic_star, R.string.star, () -> star(new ArrayList<>(chosen))));
            row.addView(Ui.iconButton(activity, R.drawable.ic_save, R.string.save, () -> save(new ArrayList<>(chosen))));
            row.addView(Ui.iconButton(activity, R.drawable.ic_share, R.string.share, () -> share(new ArrayList<>(chosen))));
            if (swarm.may("user_delete_image")) row.addView(Ui.iconButton(activity, R.drawable.ic_delete, R.string.delete, () -> delete(new ArrayList<>(chosen))));
            header.addView(row);
            return;
        }
        header.addView(top(text(R.string.tab_gallery), false,
                Ui.iconButton(activity, searching ? R.drawable.ic_close : R.drawable.ic_search, searching ? R.string.close_search : R.string.search, () -> {
                    searching = !searching;
                    if (!searching && !wanted.isEmpty()) {
                        wanted = "";
                        load();
                    }
                    fillHeader();
                    if (searching) Ui.keyboard(search, true);
                }),
                Ui.iconButton(activity, R.drawable.ic_sort, R.string.sort, this::sort),
                Ui.iconButton(activity, R.drawable.ic_refresh, R.string.refresh, this::load)));
        if (searching) {
            search = Ui.input(activity, text(R.string.search_gallery), wanted, Ui.NAME);
            search.setBackground(Ui.shape(activity, R.color.card, 14));
            Ui.typed(search, text -> {
                wanted = text.trim();
                Work.MAIN.removeCallbacks(searched);
                Work.MAIN.postDelayed(searched, 500);
            });
            LinearLayout.LayoutParams params = Ui.wide();
            params.setMargins(dp(12), 0, dp(12), dp(8));
            header.addView(search, params);
        }
    }

    private final Runnable searched = this::load;

    private void sort() {
        List<String> ways = new ArrayList<>();
        Collections.addAll(ways, "Date", "Name", "Random");
        Sheet.choose(activity, text(R.string.sort), ways, way -> text(way.equals("Date") ? R.string.sort_date : way.equals("Name") ? R.string.sort_name : R.string.sort_random), null, sort, way -> {
            sort = way;
            load();
        });
    }

    private void fillFolders() {
        folders.removeAllViews();
        Ui.addChip(folders, Ui.chip(activity, text(R.string.all), folder.isEmpty(), () -> go("")));
        if (!folder.isEmpty()) {
            // The way back up, one step after the other
            String way = "";
            for (String part : folder.split("/")) {
                way = way.isEmpty() ? part : way + "/" + part;
                String to = way;
                Ui.addChip(folders, Ui.chip(activity, part.equals(STARRED) ? "★ " + text(R.string.starred) : part, true, () -> go(to)));
            }
        }
        List<String> direct = new ArrayList<>();
        for (String one : inside) if (!one.contains("/")) direct.add(one);
        direct.sort(Collections.reverseOrder(String.CASE_INSENSITIVE_ORDER));
        if (direct.remove(STARRED)) direct.add(0, STARRED);
        for (String one : direct) {
            String to = folder.isEmpty() ? one : folder + "/" + one;
            Ui.addChip(folders, Ui.chip(activity, to.equals(STARRED) ? "★ " + text(R.string.starred) : one, false, () -> go(to)));
        }
        Ui.show(strip, folders.getChildCount() > 1);
    }

    private void go(String to) {
        folder = to;
        load();
    }

    private void load() {
        Api api = swarm.api;
        if (api == null) {
            fillNotes();
            return;
        }
        loading = true;
        trouble = null;
        loaded = api;
        finished = done();
        int mine = ++turn;
        String from = folder;
        fillNotes();
        Work.run(() -> api.call("ListImages", "path", from, "depth", DEPTH, "sortBy", sort, "sortReverse", false, "filter", wanted.isEmpty() ? null : wanted), o -> {
            if (mine != turn) return;
            loading = false;
            inside = Json.texts(o, "folders");
            shots.clear();
            for (JSONObject file : Json.objects(o.optJSONArray("files"))) {
                String path = (from.isEmpty() ? "" : from + "/") + Json.text(file, "src", "");
                shots.add(new Shot(api.view(path, true), path, Json.text(file, "metadata")));
            }
            chosen.clear();
            fillHeader();
            fillFolders();
            fillNotes();
            rows.notifyDataSetChanged();
        }, e -> {
            if (mine != turn) return;
            loading = false;
            trouble = e;
            if (e.passing()) swarm.lost(e);
            // The folder may be gone, for example yesterday's after everything in it was deleted
            if (!from.isEmpty() && e.kind == Trouble.Kind.SWARM) {
                go("");
                return;
            }
            fillNotes();
        });
    }

    private void fillNotes() {
        notes.removeAllViews();
        if (swarm.gone() && (swarm.api == null || trouble != null)) {
            notes.addView(TroubleWords.connection(activity), Ui.below(activity, 4));
        } else if (trouble != null) {
            notes.addView(TroubleWords.helpful(activity, trouble, this::load), Ui.below(activity, 4));
        } else if (swarm.api == null) {
            notes.addView(Ui.quiet(activity, text(R.string.connecting)), Ui.below(activity, 8));
        } else if (loading && shots.isEmpty()) {
            notes.addView(Ui.quiet(activity, text(R.string.loading)), Ui.below(activity, 8));
        } else if (!loading && shots.isEmpty()) {
            notes.addView(Ui.quiet(activity, text(wanted.isEmpty() ? R.string.gallery_empty : R.string.nothing_found)), Ui.below(activity, 8));
        }
    }

    private int done() {
        int done = 0;
        for (io.github.eugeniusz_gienek.swarmui.swarm.Generator.Item item : swarm.items) if (item.done()) done++;
        return done;
    }

    @Override
    void shown() {
        if (loaded != swarm.api) {
            shots.clear();
            folder = "";
            rows.notifyDataSetChanged();
            load();
        } else if (finished != done() || trouble != null && !swarm.gone()) {
            load();
        } else if (shots.isEmpty() || trouble != null) {
            fillNotes();
        }
    }

    @Override
    public void news(int what) {
        if ((what & Swarm.STATE) != 0) shown();
        if ((what & Swarm.ITEMS) != 0 && !loading && chosen.isEmpty() && finished != done() && grid.getFirstVisiblePosition() == 0) load();
    }

    @Override
    boolean back() {
        if (!chosen.isEmpty()) {
            none();
            return true;
        }
        if (!folder.isEmpty()) {
            go(folder.contains("/") ? folder.substring(0, folder.lastIndexOf('/')) : "");
            return true;
        }
        return false;
    }

    private void none() {
        chosen.clear();
        fillHeader();
        rows.notifyDataSetChanged();
    }

    // ---- One picture in the grid ----

    private View cell(Shot shot, View old) {
        FrameLayout cell;
        if (old == null) {
            cell = new FrameLayout(activity) {
                @Override
                protected void onMeasure(int width, int height) {
                    super.onMeasure(width, View.MeasureSpec.makeMeasureSpec(View.MeasureSpec.getSize(width), View.MeasureSpec.EXACTLY));
                }
            };
            ImageView picture = new ImageView(activity);
            picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
            picture.setBackgroundColor(activity.getColor(R.color.card));
            cell.addView(picture, new FrameLayout.LayoutParams(Ui.FULL, Ui.FULL));
            ImageView sign = Ui.icon(activity, R.drawable.ic_play, R.color.on_dark);
            sign.setBackground(Ui.shape(activity, R.color.shade, 14));
            cell.addView(sign, new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.BOTTOM | Gravity.START));
            ImageView star = Ui.icon(activity, R.drawable.ic_star_on, R.color.accent);
            cell.addView(star, new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.TOP | Gravity.END));
            ImageView check = Ui.icon(activity, R.drawable.ic_check, R.color.on_accent);
            check.setBackground(Ui.shape(activity, R.color.accent, 16));
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(32), dp(32), Gravity.TOP | Gravity.START);
            params.setMargins(dp(6), dp(6), 0, 0);
            cell.addView(check, params);
            cell.setForeground(Ui.tappable(activity, 0, 0));
        } else {
            cell = (FrameLayout) old;
        }
        String sort = shot.sort();
        if (swarm.api != null) Pictures.get(activity).show((ImageView) cell.getChildAt(0), swarm.api, sort.equals("html") ? null : Pictures.small(swarm.api, shot.src), dp(across() + 48), null);
        Ui.show(cell.getChildAt(1), !sort.equals("image"));
        Ui.show(cell.getChildAt(2), shot.starred());
        Ui.show(cell.getChildAt(3), chosen.contains(shot));
        cell.setContentDescription(Saved.name(shot.src));
        cell.setOnClickListener(v -> {
            if (!chosen.isEmpty()) choose(shot);
            else activity.open(new PicturePage(activity, shots, shots.indexOf(shot), () -> rows.notifyDataSetChanged()));
        });
        cell.setOnLongClickListener(v -> {
            choose(shot);
            return true;
        });
        return cell;
    }

    private void choose(Shot shot) {
        if (!chosen.remove(shot)) chosen.add(shot);
        fillHeader();
        rows.notifyDataSetChanged();
    }

    // ---- Many at once ----

    /** Does something with each, and says at the end how many didn't work. */
    private interface Each {
        void with(Api api, Shot shot) throws IOException;
    }

    private void each(List<Shot> all, int says, Each what, Runnable then) {
        Api api = swarm.api;
        if (api == null) return;
        none();
        Ui.say(activity, says);
        Work.run(() -> {
            String failed = null;
            int bad = 0;
            for (Shot shot : all) {
                try {
                    what.with(api, shot);
                } catch (IOException e) {
                    bad++;
                    failed = e.getMessage();
                }
            }
            return bad == 0 ? "" : activity.getResources().getQuantityString(R.plurals.some_failed, bad, bad) + "\n" + failed;
        }, failed -> {
            if (failed.isEmpty()) Ui.say(activity, R.string.all_done);
            else new Sheet(activity).title(text(R.string.not_all)).words(failed).show();
            then.run();
        }, e -> Ui.say(activity, TroubleWords.title(activity, e)));
    }

    private void star(List<Shot> all) {
        all.removeIf(Shot::starred);
        each(all, R.string.working, (api, shot) -> api.call("ToggleImageStarred", "path", shot.path), this::load);
    }

    private void save(List<Shot> all) {
        if (!Saved.allowed(activity)) {
            activity.ask(Manifest.permission.WRITE_EXTERNAL_STORAGE, granted -> {
                if (granted) save(all);
                else Ui.say(activity, R.string.save_not_allowed);
            });
            return;
        }
        each(all, R.string.saving, (api, shot) -> Saved.save(activity, Pictures.get(activity).fetch(api, Pictures.address(api, shot.src), null, null), Saved.name(shot.src), swarm.store.is(Store.SAVE_BARE, false)), () -> { });
    }

    private void share(List<Shot> all) {
        new Sheet(activity).title(text(R.string.share))
                .item(R.drawable.ic_image, text(R.string.share_bare), text(R.string.share_bare_words), () -> send(all, true))
                .item(R.drawable.ic_reuse, text(R.string.share_full), text(R.string.share_full_words), () -> send(all, false)).show();
    }

    private void send(List<Shot> all, boolean bare) {
        Api api = swarm.api;
        if (api == null) return;
        none();
        Work.run(() -> {
            ArrayList<Uri> uris = new ArrayList<>();
            for (Shot shot : all) {
                File file = Pictures.get(activity).fetch(api, Pictures.address(api, shot.src), null, null);
                uris.add(Saved.forOthers(activity, file, uris.size() + "-" + Saved.name(shot.src), bare));
            }
            return uris;
        }, uris -> {
            Intent send = new Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ClipData clip = ClipData.newRawUri(null, uris.get(0));
            for (int i = 1; i < uris.size(); i++) clip.addItem(new ClipData.Item(uris.get(i)));
            send.setClipData(clip);
            activity.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        }, e -> Ui.say(activity, TroubleWords.title(activity, e)));
    }

    private void delete(List<Shot> all) {
        Sheet.ask(activity, activity.getResources().getQuantityString(R.plurals.delete_many, all.size(), all.size()), text(R.string.delete_words), text(R.string.delete),
                () -> each(all, R.string.deleting, (api, shot) -> api.call("DeleteImage", "path", shot.path), () -> {
                    swarm.items.removeIf(item -> all.stream().anyMatch(shot -> shot.src.equals(item.src)));
                    load();
                }));
    }
}
