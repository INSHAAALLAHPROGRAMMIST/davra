package org.telegram.fork.tools;

import org.telegram.tgnet.InputSerializedData;
import org.telegram.tgnet.OutputSerializedData;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLParseException;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.Vector;

/**
 * The public API methods that the official app does not call and so does not describe: the search of sent media and
 * the export of the owner's own data. Written after https://core.telegram.org/schema.
 */
public final class ForkRequests {

    private ForkRequests() {
    }

    /** messages.searchSentMedia */
    public static final class SearchSentMedia extends TLObject {
        public String q = "";
        public TLRPC.MessagesFilter filter;
        public int limit;

        @Override
        public TLObject deserializeResponse(InputSerializedData stream, int constructor, boolean exception) {
            return TLRPC.messages_Messages.TLdeserialize(stream, constructor, exception);
        }

        @Override
        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(0x107e31a0);
            stream.writeString(q);
            filter.serializeToStream(stream);
            stream.writeInt32(limit);
        }
    }

    /** account.takeout */
    public static final class Takeout extends TLObject {
        public long id;
    }

    /** account.initTakeoutSession; files are never asked for, the export holds words only. */
    public static final class InitTakeout extends TLObject {
        public boolean contacts;
        public boolean users;
        public boolean chats;
        public boolean megagroups;
        public boolean channels;

        @Override
        public TLObject deserializeResponse(InputSerializedData stream, int constructor, boolean exception) {
            if (constructor != 0x4dba4501) {
                TLParseException.doThrowOrLog(stream, "account.Takeout", constructor, exception);
                return null;
            }
            Takeout takeout = new Takeout();
            takeout.id = stream.readInt64(exception);
            return takeout;
        }

        @Override
        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(0x8ef3eab0);
            int flags = 0;
            flags = setFlag(flags, FLAG_0, contacts);
            flags = setFlag(flags, FLAG_1, users);
            flags = setFlag(flags, FLAG_2, chats);
            flags = setFlag(flags, FLAG_3, megagroups);
            flags = setFlag(flags, FLAG_4, channels);
            stream.writeInt32(flags);
        }
    }

    /** account.finishTakeoutSession */
    public static final class FinishTakeout extends TLObject {
        public boolean success;

        @Override
        public TLObject deserializeResponse(InputSerializedData stream, int constructor, boolean exception) {
            return TLRPC.Bool.TLdeserialize(stream, constructor, exception);
        }

        @Override
        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(0x1d2652ee);
            stream.writeInt32(setFlag(0, FLAG_0, success));
        }
    }

    /** invokeWithTakeout: runs another request inside the export. */
    public static final class WithTakeout extends TLObject {
        private final long id;
        private final TLObject query;

        public WithTakeout(long id, TLObject query) {
            this.id = id;
            this.query = query;
        }

        @Override
        public TLObject deserializeResponse(InputSerializedData stream, int constructor, boolean exception) {
            return query.deserializeResponse(stream, constructor, exception);
        }

        @Override
        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(0xaca9fd2e);
            stream.writeInt64(id);
            query.serializeToStream(stream);
        }
    }

    /** messageRange */
    public static final class Range extends TLObject {
        public int min;
        public int max;

        static Range read(InputSerializedData stream, int constructor, boolean exception) {
            if (constructor != 0x0ae30253) {
                TLParseException.doThrowOrLog(stream, "MessageRange", constructor, exception);
                return null;
            }
            Range range = new Range();
            range.min = stream.readInt32(exception);
            range.max = stream.readInt32(exception);
            return range;
        }

        @Override
        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(0x0ae30253);
            stream.writeInt32(min);
            stream.writeInt32(max);
        }
    }

    /** invokeWithMessagesRange: runs another request over one part of the history. */
    public static final class WithRange extends TLObject {
        private final Range range;
        private final TLObject query;

        public WithRange(Range range, TLObject query) {
            this.range = range;
            this.query = query;
        }

        @Override
        public TLObject deserializeResponse(InputSerializedData stream, int constructor, boolean exception) {
            return query.deserializeResponse(stream, constructor, exception);
        }

        @Override
        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(0x365275f2);
            range.serializeToStream(stream);
            query.serializeToStream(stream);
        }
    }

    /** messages.getSplitRanges */
    public static final class GetSplitRanges extends TLObject {
        @Override
        public TLObject deserializeResponse(InputSerializedData stream, int constructor, boolean exception) {
            return Vector.TLDeserialize(stream, constructor, exception, Range::read);
        }

        @Override
        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(0x1cff7e08);
        }
    }

    /** savedPhoneContact */
    public static final class SavedContact extends TLObject {
        public String phone;
        public String firstName;
        public String lastName;
        public int date;

        static SavedContact read(InputSerializedData stream, int constructor, boolean exception) {
            if (constructor != 0x1142bd56) {
                TLParseException.doThrowOrLog(stream, "SavedContact", constructor, exception);
                return null;
            }
            SavedContact contact = new SavedContact();
            contact.phone = stream.readString(exception);
            contact.firstName = stream.readString(exception);
            contact.lastName = stream.readString(exception);
            contact.date = stream.readInt32(exception);
            return contact;
        }
    }

    /** contacts.getSaved; answered only inside an export. */
    public static final class GetSaved extends TLObject {
        @Override
        public TLObject deserializeResponse(InputSerializedData stream, int constructor, boolean exception) {
            return Vector.TLDeserialize(stream, constructor, exception, SavedContact::read);
        }

        @Override
        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(0x82f1e39f);
        }
    }

    /** channels.getLeftChannels; answered only inside an export. */
    public static final class GetLeftChannels extends TLObject {
        public int offset;

        @Override
        public TLObject deserializeResponse(InputSerializedData stream, int constructor, boolean exception) {
            return TLRPC.messages_Chats.TLdeserialize(stream, constructor, exception);
        }

        @Override
        public void serializeToStream(OutputSerializedData stream) {
            stream.writeInt32(0x8341ecc0);
            stream.writeInt32(offset);
        }
    }
}
