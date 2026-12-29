package io.github.eugeniusz_gienek.swarmui;

import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;

import java.util.List;
import java.util.function.BiFunction;

/** Shows a list, one view for each. */
final class Rows<T> extends BaseAdapter {
    private final List<T> all;
    private final BiFunction<T, View, View> make;

    /** make gets a view that's no longer needed, or null. It may ignore it. */
    Rows(List<T> all, BiFunction<T, View, View> make) {
        this.all = all;
        this.make = make;
    }

    @Override
    public int getCount() {
        return all.size();
    }

    @Override
    public T getItem(int at) {
        return all.get(at);
    }

    @Override
    public long getItemId(int at) {
        return at;
    }

    @Override
    public View getView(int at, View old, ViewGroup parent) {
        return make.apply(all.get(at), old);
    }
}
