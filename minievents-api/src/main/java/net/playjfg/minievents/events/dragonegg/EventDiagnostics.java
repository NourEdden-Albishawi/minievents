package net.playjfg.minievents.events.dragonegg;

import java.time.Instant;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.command.CommandSender;

final class EventDiagnostics {
    static final List<String> TESTS=List.of("check","clock","trade","steps","smp");
    private static final TextColor CYAN=TextColor.color(0x37BEF8);
    private static final DateTimeFormatter TIMESTAMP=DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss XXX");

    private EventDiagnostics() {}

    static Component line(String label,String detail) {
        return Component.text(label,CYAN).append(Component.text(" | "+detail,NamedTextColor.GRAY));
    }

    static String result(boolean ready) { return ready ? "READY" : "UNAVAILABLE"; }

    static void clock(CommandSender sender,Settings settings,String root,String input) {
        var now=Instant.now().atZone(settings.zone);
        var sample=now;
        if (input!=null) {
            try {
                if (!input.matches("[0-9]{2}:[0-9]{2}")) throw new DateTimeParseException("Expected HH:mm",input,0);
                sample=now.toLocalDate().atTime(LocalTime.parse(input)).atZone(settings.zone);
            } catch (DateTimeParseException invalid) {
                sender.sendMessage(line(root+" clock HH:mm","اكتب وقت بصيغة 24 ساعة، مثل 13:00."));
                return;
            }
        }
        sender.sendMessage(line(settings.zone.getId(),TIMESTAMP.format(sample)+" | "+(input==null?"الوقت الحالي":"محاكاة")));
        boolean open=settings.scheduled(sample.toInstant().toEpochMilli());
        sender.sendMessage(line("Schedule "+(open?"OPEN":"CLOSED"),settings.from+" → "+settings.until+" | "+settings.integer("event.days",1,365)+" أيام"));
    }

    static void trade(CommandSender sender) {
        sender.sendMessage(line("اختبار التداول", "على سيرفر الاختبار خل اللاعب يحمل بيضة الأفنت."));
        sender.sendMessage(line("/sell و /sell all", "حاول تبيع البيضة مع غرض عادي. تأكد إن البيضة تظل معك."));
        sender.sendMessage(line("/ah sell 100", "جرّبه بيع عادي وبعد تفعيل /ah fastsell. لا يظهر عرض للبيضة."));
        sender.sendMessage(line("/orders", "حاول تسليم البيضة لطلب. تأكد إن كمية الطلب والرصيد ما تتغيّر."));
    }

    static void steps(CommandSender sender) {
        sender.sendMessage(line("اختبار دورة الأفنت", "نفّذ الخطوات على سيرفر الاختبار مع لاعبين من تيمين."));
        sender.sendMessage(line("/degg start", "داخل النافذة التقط البيضة وتأكد من البوس بار والبوصلة ونقلها بعد قتل حاملها."));
        sender.sendMessage(line("/degg activity off / on / auto", "تأكد إن البيضة تختفي وترجع وإن auto يرجّع جدول الرياض."));
        sender.sendMessage(line("/degg pause / resume", "تأكد إن حالة الأفنت ترجع وإن الجوائز تتوقف وقت التعليق."));
        sender.sendMessage(line("/degg stop", "شيّك تسليم الجائزة والتذكار، وبعدها جرّب إعادة استدعاء التنين."));
    }

    static void smp(CommandSender sender) {
        sender.sendMessage(line("اختبارات SMP", "نفّذها بحساب تجريبي على سيرفر الاختبار."));
        sender.sendMessage(line("/achest view <player>", "جرّب تنزيل رتبة اللاعب ثم إرجاعها وتأكد من بقاء الأغراض."));
        sender.sendMessage(line("/rtp overworld / nether / end", "جرّب النقل لكل عالم وتأكد إن /rtp لحاله يفتح القائمة."));
        sender.sendMessage(line("/sell edit", "احمِ غرض وجرب /sell و /sell all ثم ألغِ الحماية وجرب بيعه."));
        sender.sendMessage(line("Spawner XP", "البس درع متضرر عليه Mending واجمع الإكسبي."));
        sender.sendMessage(line("/settings → Scoreboard → Vote Party", "طفّ الخيار ثم شغّله وتأكد من اختفاء ورجوع العدّاد والشريط."));
        sender.sendMessage(line("/orders", "جرّب الإلغاء ثم التأكيد. تأكد إن الإلغاء يرجّع الأغراض وإن التأكيد يحتسب التسليم مرة واحدة."));
        sender.sendMessage(line("Common Key", "افتح الكريت بمفتاح تجريبي وتأكد من الأنميشن واستلام جائزة واحدة حتى لو قفلت القائمة."));
    }
}
