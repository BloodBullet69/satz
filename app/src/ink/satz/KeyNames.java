package ink.satz;

import android.content.Context;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import ink.satz.keyboard.R;

/**
 * Two names for every control of the keyboard (#103). The id is a fixed English name ("Space", "Suggest tomorrow") that
 * code and the instrumentation tests use; it travels to accessibility clients as the node extra {@link #EXTRA}. The
 * description is what TalkBack speaks, in the system language. Nothing visible changes.
 */
final class KeyNames {
    /** Node extra with the key's id; the tests in app/qa find keys by it. For suggestion chips and clipboard rows the id holds the
     *  word or clip, which their description and text already show; nothing that is not on screen. */
    static final String EXTRA="ink.satz.key";
    private static final View.AccessibilityDelegate ID=new View.AccessibilityDelegate(){
        @Override public void onInitializeAccessibilityNodeInfo(View host,AccessibilityNodeInfo info){
            super.onInitializeAccessibilityNodeInfo(host,info);Object id=host.getTag(R.id.key_id);if(id!=null)info.getExtras().putString(EXTRA,id.toString());
        }
    };
    private KeyNames(){}
    /** Gives the view its id and the spoken description for that id. */
    static <V extends View> V name(V v,String id){return name(v,id,spoken(v.getContext(),id));}
    static <V extends View> V name(V v,String id,CharSequence spoken){v.setTag(R.id.key_id,id);v.setContentDescription(spoken);v.setAccessibilityDelegate(ID);return v;}
    /** The id of a named view, or "" for any other. */
    static String id(View v){Object id=v==null?null:v.getTag(R.id.key_id);return id==null?"":id.toString();}
    /** Spoken name of a fixed id in the system language; an id without its own text (a letter, a digit) is spoken as it is. */
    static String spoken(Context c,String id){
        int res=text(id);return res==0?id:c.getString(res);
    }
    private static int text(String id){
        switch(id){
            case "Insert result":return R.string.kb_calc_insert;case "Calculator":return R.string.kb_calc_title;case "Calculator mode":return R.string.kb_a11y_calc_mode;case "Number mode":return R.string.kb_a11y_number_mode;
            case "Shift":return R.string.kb_a11y_shift;case "Delete":return R.string.kb_a11y_delete;case "Enter":return R.string.kb_a11y_enter;
            case "Symbols":return R.string.kb_a11y_symbols;case "More symbols":return R.string.kb_a11y_more_symbols;
            case "Comma":return R.string.kb_a11y_comma;case "Slash":return R.string.kb_a11y_slash;case "Period":return R.string.kb_a11y_period;case "Space":return R.string.kb_space;
            case "Minus":return R.string.kb_a11y_minus;case "Decimal":return R.string.kb_a11y_decimal;
            case "Go":return R.string.kb_action_go;case "Search":return R.string.kb_action_search;case "Send":return R.string.kb_action_send;
            case "Next":return R.string.kb_action_next;case "Done":return R.string.kb_action_done;
            case "Move left":return R.string.kb_a11y_move_left;case "Move up":return R.string.kb_a11y_move_up;
            case "Move down":return R.string.kb_a11y_move_down;case "Move right":return R.string.kb_a11y_move_right;
            case "Return to keys":return R.string.kb_return_to_keys;case "Back":return R.string.kb_a11y_back;
            case "Search emoji":return R.string.kb_search_emoji;case "Browse emoji":return R.string.kb_a11y_browse_emoji;
            case "Tools":return R.string.kb_a11y_tools;case "Settings":return R.string.kb_a11y_settings;case "Layout":return R.string.kb_a11y_layout;
            case "Private":return R.string.kb_a11y_private;case "Microphone":return R.string.kb_a11y_microphone;
            case "Clipboard":return R.string.kb_panel_clipboard;case "Snippets":return R.string.kb_panel_snippets;case "Emoji":return R.string.kb_panel_emoji;
            case "Cursor":return R.string.kb_a11y_cursor;case "Undo":return R.string.kb_undo;case "Redo":return R.string.kb_redo;
            case "Bring back deleted text":return R.string.kb_bring_back_deleted;case "Dismiss deleted text":return R.string.kb_a11y_dismiss_deleted;case "Dismiss checked sentence":return R.string.kb_a11y_dismiss_sentence_check;
            case "Empty suggestion":return R.string.kb_a11y_empty_suggestion;
            case "Hide suggestions":return R.string.kb_a11y_hide_suggestions;case "Suggest words":return R.string.kb_a11y_suggest_words;
            case "Enable clipboard history":return R.string.kb_enable_clips;
            case "Pin clip":return R.string.kb_a11y_pin_clip;case "Unpin clip":return R.string.kb_a11y_unpin_clip;
            case "Add to favorites":return R.string.kb_a11y_add_favorite;case "Remove from favorites":return R.string.kb_a11y_remove_favorite;
            case "Remove clip":return R.string.kb_a11y_remove_clip;
            case "Keep audio":return R.string.kb_a11y_keep_audio;case "Discard recording":return R.string.kb_a11y_discard_recording;
            case "Cancel retry":return R.string.kb_a11y_cancel_retry;case "Confirm retry":return R.string.kb_a11y_confirm_retry;
            case "Cancel dictation":return R.string.kb_a11y_cancel_dictation;case "Retry dictation here":return R.string.kb_a11y_retry_dictation;
            case "Finish recording":return R.string.kb_a11y_finish_recording;
            case "Recording audio":return R.string.kb_a11y_recording;case "Transcribing offline":return R.string.kb_a11y_transcribing;
            default:return 0;
        }
    }
}
