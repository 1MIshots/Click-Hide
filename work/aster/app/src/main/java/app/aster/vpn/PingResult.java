package app.aster.vpn;

/** One stored presentation choice for completed and in-flight latency results. */
final class PingResult {
    static String label(Long value,String mode){if(value==null)return "—";if(value==-2)return "…";if(value<0)return mode.equals("status")?"Недоступен":mode.equals("both")?"× н/д":"н/д";return mode.equals("status")?"Доступен":(mode.equals("both")?"● ":"")+value+" мс";}
    static String description(Long value){return value==null?"Не проверен":value==-2?"Проверяется":value<0?"Недоступен":"Доступен, "+value+" миллисекунд";}
    static int width(String mode){return mode.equals("status")?84:mode.equals("both")?88:62;}
}
