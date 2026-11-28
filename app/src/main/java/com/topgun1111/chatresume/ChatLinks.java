package com.topgun1111.chatresume;

import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ChatLinks {
    static final String HOME = "https://chatgpt.com/";
    private static final Pattern URL = Pattern.compile("https://[^\\s<>\"']+", Pattern.CASE_INSENSITIVE);
    private static final Pattern CONVERSATION = Pattern.compile(
        "/(?:g/[a-zA-Z0-9_-]{2,160}/)?c/[a-zA-Z0-9-]{8,100}/?");

    static String extract(CharSequence text) {
        if (text == null || text.length() > 16000) return null;
        Matcher matcher = URL.matcher(text);
        while (matcher.find()) {
            String candidate = matcher.group().replaceFirst("[).,;!\\]]+$", "");
            try {
                URI uri = URI.create(candidate);
                String host = uri.getHost();
                if (!"chatgpt.com".equalsIgnoreCase(host) && !"chat.openai.com".equalsIgnoreCase(host)) continue;
                if (uri.getUserInfo() != null || uri.getPort() != -1) continue;
                String path = uri.getRawPath();
                if (CONVERSATION.matcher(path).matches()) {
                    return HOME + path.substring(1).replaceFirst("/$", "");
                }
            } catch (IllegalArgumentException ignored) {
                // Other URLs in the shared text can still be valid.
            }
        }
        return null;
    }
}
