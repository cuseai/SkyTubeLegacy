/*
 * SkyTube
 * Copyright (C) 2019  Ramon Mifsud
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation (version 3 of the License).
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package free.rm.skytube.gui;

import android.content.Context;

import androidx.annotation.NonNull;

import com.bumptech.glide.GlideBuilder;
import com.bumptech.glide.annotation.GlideModule;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.load.engine.bitmap_recycle.LruBitmapPool;
import com.bumptech.glide.load.engine.cache.InternalCacheDiskCacheFactory;
import com.bumptech.glide.load.engine.cache.LruResourceCache;
import com.bumptech.glide.module.AppGlideModule;
import com.bumptech.glide.request.RequestOptions;

/**
 * Bounded Glide memory & disk cache configuration tuned for low-RAM Android 4.4.2 1280x720 devices.
 * Uses RGB_565 decoding (halving thumbnail RAM usage) with 16 MB memory cache, 8 MB bitmap pool,
 * and 32 MB internal disk cache.
 */
@GlideModule
public final class SkyTubeGlideModule extends AppGlideModule {

    private static final int MEMORY_CACHE_BYTES = 16 * 1024 * 1024;
    private static final int BITMAP_POOL_BYTES = 8 * 1024 * 1024;
    private static final int DISK_CACHE_BYTES = 32 * 1024 * 1024;

    @Override
    public void applyOptions(@NonNull Context context, @NonNull GlideBuilder builder) {
        builder.setMemoryCache(new LruResourceCache(MEMORY_CACHE_BYTES));
        builder.setBitmapPool(new LruBitmapPool(BITMAP_POOL_BYTES));
        builder.setDiskCache(new InternalCacheDiskCacheFactory(context, DISK_CACHE_BYTES));
        builder.setDefaultRequestOptions(
                new RequestOptions().format(DecodeFormat.PREFER_RGB_565));
    }

    @Override
    public boolean isManifestParsingEnabled() {
        return false;
    }
}
