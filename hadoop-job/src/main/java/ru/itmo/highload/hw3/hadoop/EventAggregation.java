package ru.itmo.highload.hw3.hadoop;

import org.apache.hadoop.conf.Configured;
import org.apache.hadoop.fs.Path;
import org.apache.hadoop.io.LongWritable;
import org.apache.hadoop.io.Text;
import org.apache.hadoop.io.Writable;
import org.apache.hadoop.mapreduce.Counters;
import org.apache.hadoop.mapreduce.Job;
import org.apache.hadoop.mapreduce.Mapper;
import org.apache.hadoop.mapreduce.Reducer;
import org.apache.hadoop.mapreduce.TaskCounter;
import org.apache.hadoop.mapreduce.lib.input.FileInputFormat;
import org.apache.hadoop.mapreduce.lib.output.FileOutputFormat;
import org.apache.hadoop.util.Tool;
import org.apache.hadoop.util.ToolRunner;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeParseException;

public final class EventAggregation extends Configured implements Tool {
    public enum InputCounter {
        MALFORMED_ROWS
    }

    public static final class Totals implements Writable {
        private long count;
        private long cents;

        void set(long count, long cents) {
            this.count = count;
            this.cents = cents;
        }

        @Override
        public void write(DataOutput out) throws IOException {
            out.writeLong(count);
            out.writeLong(cents);
        }

        @Override
        public void readFields(DataInput in) throws IOException {
            set(in.readLong(), in.readLong());
        }

        @Override
        public String toString() {
            return count + "\t" + BigDecimal.valueOf(cents, 2).toPlainString();
        }
    }

    public static final class EventMapper extends Mapper<LongWritable, Text, Text, Totals> {
        private final Text eventType = new Text();
        private final Totals totals = new Totals();

        @Override
        protected void map(LongWritable offset, Text line, Context context)
                throws IOException, InterruptedException {
            String[] fields = line.toString().split(",", -1);
            long cents;
            try {
                if (fields.length != 5 || fields[2].isBlank() || fields[2].contains("\t")
                        || Long.parseLong(fields[0]) <= 0 || Long.parseLong(fields[1]) <= 0) {
                    context.getCounter(InputCounter.MALFORMED_ROWS).increment(1);
                    return;
                }
                Instant.parse(fields[3]);
                cents = new BigDecimal(fields[4]).movePointRight(2).longValueExact();
            } catch (NumberFormatException | DateTimeParseException | ArithmeticException ex) {
                context.getCounter(InputCounter.MALFORMED_ROWS).increment(1);
                return;
            }

            eventType.set(fields[2]);
            totals.set(1, cents);
            context.write(eventType, totals);
        }
    }

    public static final class SumTotals extends Reducer<Text, Totals, Text, Totals> {
        private final Totals result = new Totals();

        @Override
        protected void reduce(Text eventType, Iterable<Totals> values, Context context)
                throws IOException, InterruptedException {
            long count = 0;
            long cents = 0;
            for (Totals value : values) {
                count = Math.addExact(count, value.count);
                cents = Math.addExact(cents, value.cents);
            }
            result.set(count, cents);
            context.write(eventType, result);
        }
    }

    @Override
    public int run(String[] args) throws Exception {
        if (args.length != 3 || !(args[2].equals("on") || args[2].equals("off"))) {
            System.err.println("Usage: hadoop jar hadoop-job.jar <input> <output> <on|off>");
            return 2;
        }
        boolean combine = args[2].equals("on");
        Job job = Job.getInstance(getConf(), "event totals by type");
        job.setJarByClass(EventAggregation.class);
        job.setMapperClass(EventMapper.class);
        if (combine) {
            job.setCombinerClass(SumTotals.class);
        }
        job.setReducerClass(SumTotals.class);
        job.setNumReduceTasks(1);
        job.setOutputKeyClass(Text.class);
        job.setOutputValueClass(Totals.class);
        FileInputFormat.addInputPath(job, new Path(args[0]));
        FileOutputFormat.setOutputPath(job, new Path(args[1]));

        if (!job.waitForCompletion(true)) {
            System.err.println("MapReduce job failed: " + job.getStatus().getFailureInfo());
            return 1;
        }
        Counters counters = job.getCounters();
        System.out.println("Combiner: " + args[2]);
        System.out.println("Map output records: " + counters.findCounter(TaskCounter.MAP_OUTPUT_RECORDS).getValue());
        System.out.println("Reduce input records: " + counters.findCounter(TaskCounter.REDUCE_INPUT_RECORDS).getValue());
        System.out.println("Malformed rows: " + counters.findCounter(InputCounter.MALFORMED_ROWS).getValue());
        return 0;
    }

    public static void main(String[] args) throws Exception {
        System.exit(ToolRunner.run(new EventAggregation(), args));
    }
}
