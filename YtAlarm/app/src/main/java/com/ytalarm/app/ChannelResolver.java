package com.ytalarm.app;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 把 @handle / 频道链接 / UC 开头的 ID 统一解析成频道 ID。
 * RSS 只认 channel_id，不认 handle，所以这一步跑一次后把结果存起来。
 */
final class ChannelResolver {

    private static final Pattern DIRECT = Pattern.compile("^(UC[0-9A-Za-z_-]{22})$");
    private static final Pattern IN_LINK = Pattern.compile("/channel/(UC[0-9A-Za-z_-]{22})");

    private static final Pattern[] FROM_HTML = new Pattern[]{
            Pattern.compile("\"channelId\"\\s*:\\s*\"(UC[0-9A-Za-z_-]{22})\""),
            Pattern.compile("\"externalId\"\\s*:\\s*\"(UC[0-9A-Za-z_-]{22})\""),
            Pattern.compile("\"browseId\"\\s*:\\s*\"(UC[0-9A-Za-z_-]{22})\""),
            Pattern.compile("channel_id=(UC[0-9A-Za-z_-]{22})"),
            Pattern.compile("youtube\\.com/channel/(UC[0-9A-Za-z_-]{22})")
    };

    private ChannelResolver() {
    }

    static String resolve(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.isEmpty()) {
            return null;
        }
        if (DIRECT.matcher(s).matches()) {
            return s;
        }
        Matcher inLink = IN_LINK.matcher(s);
        if (inLink.find()) {
            return inLink.group(1);
        }

        String url = s;
        if (!url.startsWith("http")) {
            if (url.startsWith("@")) {
                url = "https://www.youtube.com/" + url;
            } else if (url.matches("[A-Za-z0-9_.\\-]+")) {
                url = "https://www.youtube.com/@" + url;
            } else {
                url = "https://www.youtube.com/" + url;
            }
        }

        String body = Net.get(url, 15000);
        if (body == null) {
            return null;
        }
        for (Pattern p : FROM_HTML) {
            Matcher m = p.matcher(body);
            if (m.find()) {
                return m.group(1);
            }
        }
        return null;
    }
}
