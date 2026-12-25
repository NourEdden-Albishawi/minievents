package net.playjfg.bosses.config;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Something players read. It's saved in messages.yml instead of the file its class belongs to, see {@link MessagesFile}.
 * On a whole section, everything in it is. Fields with this also need the config library's Exclude.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
@interface Text {
}
